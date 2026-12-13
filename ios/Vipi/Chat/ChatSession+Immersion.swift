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
        guard pair.valid, let services = translationServices else { return nil }
        if let existing = translationOwners[pair] { return existing }
        let owner = services.makeOwner()
        if let vault { owner.attachCache(vault) }
        translationOwners[pair] = owner
        let mode = translationMode
        translationOwnerTasks[pair] = Task { @MainActor [weak self, weak owner] in
            guard let self, let owner, !self.closed else { return }
            await owner.configure(pair: pair, mode: mode)
        }
        return owner
    }

    func refreshActiveTranslationOwner(replay: Bool) {
        translationReplay?.cancel()
        let activePair = pair(for: activeConversation)
        let owner = owner(for: activePair)
        translationOwner = owner
        if let owner {
            let mode = translationMode
            Task { @MainActor [weak owner] in await owner?.configure(pair: activePair, mode: mode) }
        }
        if replay { replayTranslations() }
    }

    func closeTranslationOwners() {
        translationReplay?.cancel()
        translationReplay = nil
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
        if modeChanged {
            for (key, owner) in translationOwners {
                Task { @MainActor [weak owner] in await owner?.configure(pair: key, mode: mode) }
            }
        }
        if sourceChanged || defaultChanged || modeChanged || servicesChanged { translationGeneration += 1 }
        let activePair = self.pair(for: activeConversation)
        let owner = owner(for: activePair)
        if let owner, owner.pair != activePair || owner.mode != mode {
            await owner.configure(pair: activePair, mode: mode)
        }
        translationOwner = owner
        replayTranslations()
    }
    /// Catch up each thread through its own conversation language owner. The
    /// active thread is warmed first, while inbox previews still receive the
    /// correct target when several conversations use different overrides.
    func replayTranslations() {
        translationReplay?.cancel()
        guard let history else { return }
        let activePeer: UUID? = if case .direct(let peer)? = activeConversation { peer } else { nil }
        let threads = ((try? history.threads()) ?? []).sorted { left, right in
            if left.peer == activePeer { return true }
            if right.peer == activePeer { return false }
            return (left.latest?.createdAt ?? .min) > (right.latest?.createdAt ?? .min)
        }
        let grouped = Dictionary(grouping: groups?.historyForImmersion() ?? [], by: \.groupID)
        translationReplay = Task { @MainActor [weak self] in
            guard let self else { return }
            for thread in threads {
                let ref = ConversationRef.direct(thread.peer)
                guard let owner = translationFor(ref) else { continue }
                var before: String?
                repeat {
                    guard !Task.isCancelled, !closed, translationFor(ref) === owner else { return }
                    let page = (try? history.messages(peer: thread.peer, before: before, limit: 50)) ?? []
                    for message in page {
                        guard !Task.isCancelled, !closed, translationFor(ref) === owner else { return }
                        await owner.prepareStoredMessage(id: message.id.uuidString, text: message.text)
                        await Task.yield()
                    }
                    before = page.count == 50 ? page.map(\.cursor).min() : nil
                } while before != nil
            }
            for (groupID, messages) in grouped {
                let ref = ConversationRef.group(groupID)
                guard let owner = translationFor(ref) else { continue }
                for message in messages {
                    guard !Task.isCancelled, !closed, translationFor(ref) === owner else { return }
                    await owner.prepareStoredMessage(id: message.renderID, text: message.text)
                    await Task.yield()
                }
            }
        }
    }
}
