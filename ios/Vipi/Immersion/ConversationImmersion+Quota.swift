import CryptoKit
import Foundation
import VipiCore

extension ConversationImmersion {
    func attachQuotaCoordinator(_ coordinator: ImmersionQuotaCoordinator?) {
        if let oldCoordinator = quotaCoordinator, let oldID = quotaUnlockObserverID {
            oldCoordinator.removeUnlockObserver(oldID)
        }
        quotaUnlockObserverID = nil
        quotaCoordinator = coordinator
        guard let coordinator else { return }
        quotaUnlockObserverID = coordinator.addUnlockObserver { [weak self] drainedIds in
            self?.drainUnlockedPausedItems(drainedIds)
        }
    }

    func detachQuotaCoordinator() {
        if let oldCoordinator = quotaCoordinator, let oldID = quotaUnlockObserverID {
            oldCoordinator.removeUnlockObserver(oldID)
        }
        quotaUnlockObserverID = nil
        quotaCoordinator = nil
    }

    func visiblePausedMessageIDs() -> [String] {
        var seen = Set<String>()
        var ids: [String] = []
        for (identity, phase) in phases where phase == .quotaPaused {
            guard visibleTranslations[identity] != nil else { continue }
            if seen.insert(identity.messageID).inserted {
                ids.append(identity.messageID)
            }
        }
        return ids
    }

    func hasAnyExistingImmersion(for messageID: String) -> Bool {
        if translations.keys.contains(where: { $0.messageID == messageID }) {
            return true
        }
        let writer = cacheWriter
        guard !writer.shouldAbort, let vault = cacheVault else { return false }
        let shaPrefix = SHA256.hash(data: Data(messageID.utf8)).map { String(format: "%02x", $0) }.joined() + "/"
        let wordPlanPrefix = planPrefix(messageID)
        return
            (try? vault.readTransaction(shouldAbort: { writer.shouldAbort }) {
                let fullHits = try vault.pageIDs(
                    "full-message-translation", prefix: shaPrefix, before: nil, limit: 1)
                if !fullHits.isEmpty { return true }
                let planHits = try vault.pageIDs(
                    "message-word-plan", prefix: wordPlanPrefix, before: nil, limit: 1)
                return !planHits.isEmpty
            }) == true
    }

    /// Evaluates Phase 0 rolling-24h quota AFTER missing-model checks and exemptions
    /// (`restoredFromHistory`, `alreadyInTargetLanguage`, existing Shallow↔Deep re-render).
    /// Returns `true` if translation may proceed, or `false` after entering silent `.quotaPaused`.
    func quotaPreCheckBeforeTranslation(
        for identity: ImmersionRequestIdentity,
        isRestoredHistory: Bool = false,
        isAlreadyTargetLanguage: Bool = false
    ) -> Bool {
        guard let coordinator = quotaCoordinator else { return true }
        if isRestoredHistory {
            _ = coordinator.recordExemptInteraction(.historyImportOrScroll)
            return true
        }
        if isAlreadyTargetLanguage {
            _ = coordinator.recordExemptInteraction(.alreadyInTargetLanguage)
            return true
        }
        if hasAnyExistingImmersion(for: identity.messageID) {
            quotaExemptExistingMessageIDs.insert(identity.messageID)
            _ = coordinator.recordExemptInteraction(.shallowDeepToggleExisting)
            return true
        }
        // Do not silently burn reopened rolling-24h slots on older paused backlog items in background.
        if coordinator.isPausedBacklogItem(identity.messageID) && !coordinator.hasUnlimitedImmersion {
            phases[identity] = .quotaPaused
            touchResident(identity)
            return false
        }
        let event = Self.chatQuotaEvent(for: identity.messageID)
        let decision = coordinator.preCheckBeforeTranslation(
            event: event,
            itemId: identity.messageID,
            isExplicitUserIntent: false,
            hostTarget: checkoutHostTarget
        )
        if decision.outcome == .silentPause || decision.outcome == .openPrefetchedCheckout {
            phases[identity] = .quotaPaused
            touchResident(identity)
            revision += 1
            return false
        }
        if decision.outcome == .allowAndCount {
            quotaReservedMessageIDs.insert(identity.messageID)
        }
        return true
    }

    /// Releases an unconsumed in-flight slot reservation when translation fails, cancels, or abstains.
    func quotaReleasePendingImmersion(for identity: ImmersionRequestIdentity) {
        quotaExemptExistingMessageIDs.remove(identity.messageID)
        if quotaReservedMessageIDs.remove(identity.messageID) != nil {
            quotaCoordinator?.releasePendingImmersion(itemId: identity.messageID)
        }
    }

    func releaseAllPendingQuotaReservations() {
        guard !quotaReservedMessageIDs.isEmpty else { return }
        let ids = quotaReservedMessageIDs
        quotaReservedMessageIDs.removeAll()
        for id in ids {
            quotaCoordinator?.releasePendingImmersion(itemId: id)
        }
    }

    /// Commits `+1` unique immersion strictly AFTER on-device translation succeeds.
    func quotaCommitSuccessfulImmersion(
        for identity: ImmersionRequestIdentity,
        isRestoredHistory: Bool = false,
        isAlreadyTargetLanguage: Bool = false
    ) {
        quotaReservedMessageIDs.remove(identity.messageID)
        if quotaExemptExistingMessageIDs.remove(identity.messageID) != nil {
            return
        }
        guard let coordinator = quotaCoordinator else { return }
        guard !isRestoredHistory, !isAlreadyTargetLanguage else {
            coordinator.releasePendingImmersion(itemId: identity.messageID)
            return
        }
        let event = Self.chatQuotaEvent(for: identity.messageID)
        _ = coordinator.commitSuccessfulImmersion(event: event, itemId: identity.messageID)
    }

    /// Handles explicit user intent on a `.quotaPaused` bubble (tap to immerse/listen or tap
    /// subtle paused indicator): consumes a reopened rolling-24h slot if available, or opens
    /// the pre-fetched one-sheet checkout when still at the `100/24h` cap.
    func handleExplicitPausedTap(_ identity: ImmersionRequestIdentity, bypassSuppression: Bool = false) {
        guard !closed, let coordinator = quotaCoordinator else { return }
        let decision = coordinator.evaluateExplicitPausedTap(
            itemId: identity.messageID,
            bypassPauseWaveSuppression: bypassSuppression,
            hostTarget: checkoutHostTarget
        )
        switch decision.outcome {
        case .allowAndCount, .allowAlreadyCounted, .allowUnlimitedEntitled:
            phases.removeValue(forKey: identity)
            revision += 1
            Task { @MainActor [weak self] in
                guard let self, !self.closed else { return }
                _ = await self.translatedMessage(for: identity)
            }
        case .silentPause, .openPrefetchedCheckout, .allowFreeExempt, .honestModelOrFailureNotice:
            break
        }
    }

    /// Immediately drains and immerses the tapped item followed by visible `101+` paused bubbles
    /// right after StoreKit 2 / Restore Purchases unlocks unlimited immersion.
    func drainUnlockedPausedItems(_ drainedIds: [String]) {
        guard !closed else { return }
        let pausedKeys = phases.compactMap { key, phase in
            phase == .quotaPaused ? key : nil
        }
        guard !pausedKeys.isEmpty else { return }
        let rankByID = Dictionary(
            uniqueKeysWithValues: drainedIds.enumerated().map { ($1, $0) }
        )
        let orderedKeys = pausedKeys.sorted { lhs, rhs in
            let leftRank = rankByID[lhs.messageID] ?? Int.max
            let rightRank = rankByID[rhs.messageID] ?? Int.max
            if leftRank != rightRank { return leftRank < rightRank }
            let leftVisible = visibleTranslations[lhs] != nil
            let rightVisible = visibleTranslations[rhs] != nil
            if leftVisible != rightVisible { return leftVisible }
            return lhs.messageID < rhs.messageID
        }
        for key in orderedKeys {
            phases.removeValue(forKey: key)
        }
        revision += 1
        let activeEpoch = epoch
        Task { @MainActor [weak self] in
            guard let self else { return }
            for key in orderedKeys {
                guard !self.closed, self.epoch == activeEpoch, !Task.isCancelled else { return }
                _ = await self.translatedMessage(for: key)
            }
        }
    }

    private static func chatQuotaEvent(for messageID: String) -> ImmersionInteractionEvent {
        messageID.contains("/") ? .newGroupV2MessageImmersion : .newChatMessageImmersion
    }

    enum DirectionGateResult {
        case proceed
        case failed(Phase)
        case paused
        case aborted
    }

    /// Verifies offline model availability FIRST (preserving honest missing-model copy even at
    /// `100/100`), then evaluates rolling-24h quota before invoking on-device translation.
    func checkDirectionInstalledAndQuota(
        identity: ImmersionRequestIdentity,
        direction: TranslationPair,
        active: UUID,
        isRestoredHistory: Bool
    ) async -> DirectionGateResult {
        requiredPairs[identity] = direction
        let observed = await modelStatus(direction)
        guard isActiveIdentity(identity, active: active) else { return .aborted }
        availability = observed
        guard observed == .installed else {
            if observed == .downloadable, !missingPairs.contains(direction) {
                missingPairs.append(direction)
            }
            return .failed(observed == .unsupported ? .unsupported : .needsDownload)
        }
        guard quotaPreCheckBeforeTranslation(for: identity, isRestoredHistory: isRestoredHistory) else {
            return .paused
        }
        return .proceed
    }

    /// Verifies offline model availability for Shallow mode before pausing for quota, ensuring
    /// undownloaded language packs show missing-model prompts rather than quota pause and
    /// zero-candidate messages (e.g. function words with no known words) never falsely pause.
    func checkShallowDirectionAndQuota(
        identity: ImmersionRequestIdentity,
        input: String,
        hasTokens: Bool,
        hasKnownWords: Bool,
        hasUnknownCandidates: Bool,
        isRestoredHistory: Bool,
        active: UUID
    ) async -> DirectionGateResult {
        guard hasTokens, hasKnownWords || hasUnknownCandidates else { return .proceed }
        if hasUnknownCandidates {
            let direction = TranslationPair(source: input, target: pair.target)
            requiredPairs[identity] = direction
            let available = await modelStatus(direction)
            guard isActiveIdentity(identity, active: active) else { return .aborted }
            availability = available
            guard available == .installed else {
                if available == .downloadable, !missingPairs.contains(direction) {
                    missingPairs.append(direction)
                }
                return .failed(available == .unsupported ? .unsupported : .needsDownload)
            }
        }
        guard quotaPreCheckBeforeTranslation(for: identity, isRestoredHistory: isRestoredHistory) else {
            return .paused
        }
        return .proceed
    }

    func applyShallowDirectionAndQuota(
        identity: ImmersionRequestIdentity,
        input: String,
        hasTokens: Bool,
        hasKnownWords: Bool,
        hasUnknownCandidates: Bool,
        isRestoredHistory: Bool,
        active: UUID
    ) async -> Bool {
        switch await checkShallowDirectionAndQuota(
            identity: identity, input: input, hasTokens: hasTokens,
            hasKnownWords: hasKnownWords, hasUnknownCandidates: hasUnknownCandidates,
            isRestoredHistory: isRestoredHistory, active: active)
        {
        case .proceed:
            return true
        case .failed(let phase):
            phases[identity] = phase
            touchResident(identity)
            return false
        case .paused, .aborted:
            return false
        }
    }

    func finishFullMessageCommit(
        base: FullMessageTranslation,
        identity: ImmersionRequestIdentity,
        active: UUID,
        providerCalls: Int,
        isRestoredHistory: Bool
    ) async -> FullMessageTranslation? {
        let value = await refreshReading(base, for: identity)
        guard isActiveIdentity(identity, active: active) else { return nil }
        guard encodedTranslation(value, identity: identity) != nil else {
            phases[identity] = .failed
            if providerCalls > 0 { saveFailure(.failed, identity: identity) }
            touchResident(identity)
            lastOutcome = .init(localTranslationCalls: providerCalls)
            return nil
        }
        readingRevision += 1
        saveTranslation(value, identity: identity)
        remember(value, for: identity)
        quotaCommitSuccessfulImmersion(for: identity, isRestoredHistory: isRestoredHistory)
        lastOutcome = .init(localTranslationCalls: providerCalls)
        return value
    }
}
