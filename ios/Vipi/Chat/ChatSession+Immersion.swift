import Foundation
import VipiCore

extension ChatSession {
    func defaultTargetLanguage() -> String { translationDefaultTarget }

    /// The source language belongs to the account. Only the target can be
    /// overridden by a direct or group conversation.
    func targetLanguage(_ ref: ConversationRef?) -> String {
        _ = translationGeneration
        let candidate = ref.flatMap { conversationLanguages[$0.storageKey] } ?? translationDefaultTarget
        if candidate != translationSource { return candidate }
        if translationDefaultTarget != translationSource { return translationDefaultTarget }
        return VipiLanguage.initial.first { $0.id != translationSource }?.id ?? "es"
    }

    func usesDefaultLanguage(_ ref: ConversationRef) -> Bool {
        _ = translationGeneration
        return conversationLanguages[ref.storageKey] == nil
    }

    func setConversationLanguage(_ ref: ConversationRef, target: String) {
        guard target != translationSource,
            VipiLanguage.initial.contains(where: { $0.id == target }),
            let vault
        else { return }
        do {
            try ConversationLanguageStore(vault: vault).set(ref, target: target)
            conversationLanguages[ref.storageKey] = target
            translationGeneration += 1
            if activeConversation == ref { refreshActiveTranslationOwner(replay: true) }
        } catch { return }
    }

    func useDefaultConversationLanguage(_ ref: ConversationRef) {
        guard let vault else { return }
        do {
            try ConversationLanguageStore(vault: vault).clear(ref)
            conversationLanguages.removeValue(forKey: ref.storageKey)
            translationGeneration += 1
            if activeConversation == ref { refreshActiveTranslationOwner(replay: true) }
        } catch { return }
    }

    /// Pair owners are shared across conversations. An override is conversation
    /// state; the expensive translator and encrypted result cache depend only
    /// on source, target and immersion mode.
    func translationFor(_ ref: ConversationRef) -> ConversationImmersion? {
        guard !closed else { return nil }
        _ = translationGeneration
        return owner(for: pair(for: ref))
    }

    func activateConversation(_ ref: ConversationRef) {
        if activeConversation != ref {
            activeConversation = ref
            translationGeneration += 1
            refreshActiveTranslationOwner(replay: true)
        } else if translationOwner == nil {
            refreshActiveTranslationOwner(replay: false)
        }
    }

    func pair(for ref: ConversationRef?) -> TranslationPair {
        .init(source: translationSource, target: targetLanguage(ref))
    }

    func owner(for pair: TranslationPair) -> ConversationImmersion? {
        guard !closed, pair.valid, let services = translationServices else { return nil }
        if let existing = translationOwners[pair] { return existing }
        let owner = services.makeOwner()
        owner.attachBackgroundGate(backgroundGate)
        if isInBackground || backgroundGate.isInBackground {
            owner.pauseForBackground()
        }
        if let vault { owner.attachCache(vault) }
        owner.attachQuotaCoordinator(immersionQuota)
        translationOwners[pair] = owner
        scheduleOwnerConfigureAndRefresh(owner, pair: pair, mode: translationMode)
        return owner
    }

    private func scheduleOwnerConfigureAndRefresh(
        _ owner: ConversationImmersion, pair: TranslationPair, mode: ImmersionMode
    ) {
        translationOwnerTasks[pair]?.cancel()
        translationOwnerTasks[pair] = Task { @MainActor [weak self, weak owner] in
            guard let self, let owner, !self.closed, !Task.isCancelled else { return }
            await owner.configure(pair: pair, mode: mode)
            guard !self.closed, !Task.isCancelled else { return }
            await owner.refreshAvailability()
        }
    }

    func refreshActiveTranslationOwner(replay: Bool) {
        translationReplay?.cancel()
        translationReplay = nil
        let activePair = pair(for: activeConversation)
        let existed = translationOwners[activePair] != nil
        let owner = owner(for: activePair)
        translationOwner = owner
        if let owner, existed {
            let mode = translationMode
            if owner.pair != activePair || owner.mode != mode {
                scheduleOwnerConfigureAndRefresh(owner, pair: activePair, mode: mode)
            } else if owner.availability == .checking, translationOwnerTasks[activePair] == nil {
                translationOwnerTasks[activePair] = Task { @MainActor [weak self, weak owner] in
                    guard let self, let owner, !self.closed, !Task.isCancelled else { return }
                    await owner.refreshAvailability()
                }
            }
        }
        if replay { replayTranslations() }
    }

    func closeTranslationOwners() {
        translationReplay?.cancel()
        translationReplay = nil
        needsTranslationReplayResume = false
        for task in translationOwnerTasks.values { task.cancel() }
        translationOwnerTasks.removeAll()
        for owner in translationOwners.values { owner.close() }
        translationOwners.removeAll()
        translationOwner = nil
    }

    func saveNotificationLanguage(in vault: MessageVault) throws {
        let mode: LearningContextMode = translationMode == .fullMessages ? .deep : .shallow
        try vault.transaction {
            try PeerLearningStore.syncLocalDefaultsInTransaction(
                vault, known: translationSource, practice: translationDefaultTarget, mode: mode)
            guard translationServices != nil else { return }
            let language = NotificationLanguage(
                source: translationSource, target: translationDefaultTarget, full: translationMode == .fullMessages)
            try vault.put("local", "notification-language", JSONEncoder().encode(language))
        }
    }

    private func syncActiveTranslationOwner(
        activePair: TranslationPair, mode: ImmersionMode, forceRefresh: Bool
    ) async {
        let owner = owner(for: activePair)
        translationOwner = owner
        guard let owner else { return }
        if owner.pair != activePair || owner.mode != mode {
            translationOwnerTasks.removeValue(forKey: activePair)?.cancel()
            await owner.configure(pair: activePair, mode: mode)
            guard !closed, !Task.isCancelled else { return }
            await owner.refreshAvailability()
        } else if forceRefresh || owner.availability == .checking || owner.availability == .downloadable {
            translationOwnerTasks.removeValue(forKey: activePair)?.cancel()
            await owner.refreshAvailability()
        }
    }

    func configureTranslation(
        pair: TranslationPair, mode: ImmersionMode = .incremental, services: MessageTranslationServices
    ) async {
        guard !closed else { return }
        let servicesChanged = translationServices !== services
        let sourceChanged = translationSource != pair.source
        let defaultChanged = translationDefaultTarget != pair.target
        let modeChanged = translationMode != mode
        if servicesChanged { closeTranslationOwners() }
        translationServices = services
        translationSource = pair.source
        translationDefaultTarget = pair.target
        translationMode = mode
        if let vault {
            try? saveNotificationLanguage(in: vault)
            conversationLanguages = (try? ConversationLanguageStore(vault: vault).all()) ?? conversationLanguages
            if sourceChanged {
                let store = ConversationLanguageStore(vault: vault)
                let stale = conversationLanguages.filter { $0.value == pair.source }.map(\.key)
                for key in stale {
                    try? store.clear(storageKey: key)
                    conversationLanguages.removeValue(forKey: key)
                }
            }
        }
        if sourceChanged {
            let stale = translationOwners.filter { $0.key.source != pair.source }
            for (key, owner) in stale {
                translationOwnerTasks.removeValue(forKey: key)?.cancel()
                owner.close()
                translationOwners.removeValue(forKey: key)
            }
        }
        let activePair = self.pair(for: activeConversation)
        if modeChanged {
            for (key, owner) in translationOwners where key != activePair {
                scheduleOwnerConfigureAndRefresh(owner, pair: key, mode: mode)
            }
        }
        let changed = sourceChanged || defaultChanged || modeChanged || servicesChanged
        if changed { translationGeneration += 1 }
        await syncActiveTranslationOwner(activePair: activePair, mode: mode, forceRefresh: changed)
        guard !closed, !Task.isCancelled else { return }
        replayTranslations()
    }
    /// Catch up each thread through its own conversation language owner. The
    /// active thread is warmed first, while inbox previews still receive the
    /// correct target when several conversations use different overrides.
    /// All encrypted vault page loads run off `@MainActor` in `readTransaction`.
    func replayTranslations() {
        translationReplay?.cancel()
        translationReplay = nil
        guard !closed else { return }
        guard !isInBackground, !backgroundGate.isInBackground else {
            needsTranslationReplayResume = true
            return
        }
        guard let history else { return }
        needsTranslationReplayResume = false
        let gate = backgroundGate
        let activePeer: UUID? = if case .direct(let peer)? = activeConversation { peer } else { nil }
        let activeGroup: UUID? = if case .group(let id)? = activeConversation { id } else { nil }
        let groupStore = groups?.store
        let groupIDs: [UUID] =
            if let groups {
                (groups.groups + groups.departedGroups).map(\.id).sorted { lhs, rhs in
                    if lhs == activeGroup { return true }
                    if rhs == activeGroup { return false }
                    return lhs.uuidString < rhs.uuidString
                }
            } else {
                []
            }
        translationReplay = Task { @MainActor [weak self] in
            guard let self, !gate.isInBackground else { return }
            let threadPeers: [UUID] = await Task.detached(priority: .utility) {
                guard !gate.isInBackground else { return [] }
                let loaded = (try? history.threads(shouldAbort: { gate.isInBackground })) ?? []
                return loaded.sorted { left, right in
                    if left.peer == activePeer { return true }
                    if right.peer == activePeer { return false }
                    return (left.latest?.createdAt ?? .min) > (right.latest?.createdAt ?? .min)
                }.map(\.peer)
            }.value
            for peer in threadPeers {
                guard !Task.isCancelled, !self.closed, !gate.isInBackground else { return }
                await self.replayDirectThread(peer: peer, history: history, gate: gate)
            }
            guard !Task.isCancelled, !self.closed, !gate.isInBackground, let groupStore else { return }
            for groupID in groupIDs {
                guard !Task.isCancelled, !self.closed, !gate.isInBackground else { return }
                await self.replayGroupMessages(groupID: groupID, groupStore: groupStore, gate: gate)
            }
        }
    }

    private func replayDirectThread(peer: UUID, history: ConversationHistory, gate: VaultBackgroundGate) async {
        let ref = ConversationRef.direct(peer)
        guard let owner = translationFor(ref) else { return }
        var before: String?
        repeat {
            guard !Task.isCancelled, !closed, !gate.isInBackground, translationFor(ref) === owner else { return }
            let cursor = before
            let batch: (items: [(id: String, text: String)], next: String?) = await Task.detached(
                priority: .utility
            ) {
                guard !gate.isInBackground else { return ([], nil) }
                let page =
                    (try? history.messages(peer: peer, before: cursor, limit: 50, shouldAbort: { gate.isInBackground }))
                    ?? []
                let next = page.count == 50 ? page.map(\.cursor).min() : nil
                return (
                    page.filter { !$0.hasMediaOnlyPlaceholder }.map { (id: $0.id.uuidString, text: $0.text) }, next
                )
            }.value
            guard await replayBatch(batch.items, ref: ref, owner: owner, gate: gate) else { return }
            before = batch.next
        } while before != nil
    }

    private func replayGroupMessages(groupID: UUID, groupStore: GroupsStore, gate: VaultBackgroundGate) async {
        let ref = ConversationRef.group(groupID)
        guard let owner = translationFor(ref) else { return }
        let backfillDone: Bool? = await Task.detached(priority: .utility) {
            guard !gate.isInBackground else { return nil }
            return
                (try? groupStore.vault.readTransaction(shouldAbort: { gate.isInBackground }) {
                    try GroupsStore.isHistoryBackfillDoneInTransaction(groupStore.vault, group: groupID)
                }) == true
        }.value
        guard !Task.isCancelled, !closed, !gate.isInBackground, let backfillDone else { return }
        if backfillDone {
            var before: String?
            repeat {
                guard !Task.isCancelled, !closed, !gate.isInBackground, translationFor(ref) === owner else { return }
                let cursor = before
                let batch: (items: [(id: String, text: String)], next: String?) = await Task.detached(
                    priority: .utility
                ) {
                    guard !gate.isInBackground,
                        let page = try? groupStore.historyPageWithCursor(
                            group: groupID, before: cursor, limit: 50, shouldAbort: { gate.isInBackground })
                    else { return ([], nil) }
                    let visible = page.messages.filter {
                        $0.delivery != .withheld && !$0.hasMediaOnlyPlaceholder
                    }
                    return (visible.map { (id: $0.renderID, text: $0.text) }, page.nextCursor)
                }.value
                guard await replayBatch(batch.items, ref: ref, owner: owner, gate: gate) else { return }
                before = batch.next
            } while before != nil
        } else {
            let legacy: [(id: String, text: String)] = await Task.detached(priority: .utility) {
                guard !gate.isInBackground else { return [] }
                let all = (try? groupStore.messages(groupID, shouldAbort: { gate.isInBackground })) ?? []
                return all.filter {
                    $0.features?.reaction == nil && $0.collabObj?.op != .patch && $0.delivery != .withheld
                        && !$0.hasMediaOnlyPlaceholder
                }.map { (id: $0.renderID, text: $0.text) }
            }.value
            _ = await replayBatch(legacy, ref: ref, owner: owner, gate: gate)
        }
    }

    private func replayBatch(
        _ items: [(id: String, text: String)], ref: ConversationRef, owner: ConversationImmersion,
        gate: VaultBackgroundGate
    ) async -> Bool {
        for message in items {
            guard !Task.isCancelled, !closed, !gate.isInBackground, translationFor(ref) === owner else { return false }
            await owner.prepareStoredMessage(id: message.id, text: message.text)
            await Task.yield()
        }
        return true
    }
}
