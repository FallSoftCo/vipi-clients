import Foundation

/// Pure Swift 6.2 rolling-24h (`<= 100`) unique-ID immersion ring buffer, monotonic `ServerClock`
/// rollback guard, and silent hard-pause / instant backlog unlock engine.
public enum ImmersionQuotaCore: Sendable {
    public static func resolveEffectiveClock(
        deviceNowMs: Int64,
        serverObservedMs: Int64?,
        lastObservedServerMs: Int64,
        existingEntries: [QuotaRingEntry] = []
    ) -> EffectiveQuotaClock {
        let observed = max(0, serverObservedMs ?? 0)
        let highWater = max(0, max(lastObservedServerMs, observed))
        let safeDevice = max(0, deviceNowMs)
        let effectiveNow = max(safeDevice, highWater)
        let belowEntry = existingEntries.contains { safeDevice < $0.immersedAtMs }
        let clamped = (deviceNowMs < highWater) || belowEntry
        return EffectiveQuotaClock(
            effectiveNowMs: effectiveNow,
            updatedLastObservedServerMs: highWater,
            rollbackClamped: clamped
        )
    }

    public static func sanitizeItemId(_ raw: String?) -> String? {
        guard let trimmed = raw?.trimmingCharacters(in: .whitespacesAndNewlines),
            !trimmed.isEmpty,
            trimmed.count <= ImmersionQuotaPolicy.maxItemIdLength
        else { return nil }
        for scalar in trimmed.unicodeScalars {
            if scalar.value < 0x20 || scalar.value == 0x7F { return nil }
        }
        return trimmed
    }

    public static func normalizeRingBuffer(
        state: QuotaRingBufferState,
        deviceNowMs: Int64,
        serverObservedMs: Int64? = nil
    ) -> (QuotaRingBufferState, EffectiveQuotaClock) {
        let clock = resolveEffectiveClock(
            deviceNowMs: deviceNowMs,
            serverObservedMs: serverObservedMs,
            lastObservedServerMs: state.lastObservedServerMs,
            existingEntries: state.entries
        )
        var order: [String] = []
        var deduped: [String: QuotaRingEntry] = [:]
        for entry in state.entries {
            guard let cleanId = sanitizeItemId(entry.itemId),
                entry.immersedAtMs >= 0,
                !isEntryExpired(entry, effectiveNowMs: clock.effectiveNowMs)
            else { continue }
            if let existing = deduped[cleanId] {
                if entry.immersedAtMs < existing.immersedAtMs {
                    deduped[cleanId] = QuotaRingEntry(
                        itemId: cleanId,
                        surface: entry.surface,
                        immersedAtMs: entry.immersedAtMs
                    )
                }
            } else {
                order.append(cleanId)
                deduped[cleanId] = QuotaRingEntry(
                    itemId: cleanId,
                    surface: entry.surface,
                    immersedAtMs: entry.immersedAtMs
                )
            }
        }
        let orderedEntries = order.compactMap { deduped[$0] }
        let activeList: [QuotaRingEntry]
        if orderedEntries.count <= ImmersionQuotaPolicy.freeRollingQuotaLimit {
            activeList = orderedEntries
        } else {
            let sorted = orderedEntries.sorted { $0.immersedAtMs < $1.immersedAtMs }
            activeList = Array(sorted.suffix(ImmersionQuotaPolicy.freeRollingQuotaLimit))
        }
        let activeIds = Set(activeList.map(\.itemId))
        var seenBacklog: Set<String> = []
        var cleanBacklog: [String] = []
        for rawId in state.pausedBacklogItemIds {
            guard let id = sanitizeItemId(rawId), !activeIds.contains(id) else { continue }
            if seenBacklog.insert(id).inserted {
                cleanBacklog.append(id)
                if cleanBacklog.count >= ImmersionQuotaPolicy.maxPausedBacklogItems { break }
            }
        }
        let stillAtCap = activeList.count >= ImmersionQuotaPolicy.freeRollingQuotaLimit
        let dismissedFlag = stillAtCap && state.checkoutDismissedInPauseWave
        let cleanTapped: String?
        if let tapped = sanitizeItemId(state.lastTappedPausedItemId),
            !activeIds.contains(tapped), stillAtCap
        {
            cleanTapped = tapped
        } else {
            cleanTapped = nil
        }
        let normalized = QuotaRingBufferState(
            entries: activeList,
            lastObservedServerMs: clock.updatedLastObservedServerMs,
            pausedBacklogItemIds: cleanBacklog,
            lastTappedPausedItemId: cleanTapped,
            checkoutDismissedInPauseWave: dismissedFlag
        )
        return (normalized, clock)
    }

    public static func evaluate(
        state: QuotaRingBufferState,
        request: QuotaEvaluationRequest
    ) -> QuotaEvaluationDecision {
        let (normalized, clock) = normalizeRingBuffer(
            state: state,
            deviceNowMs: request.deviceNowMs,
            serverObservedMs: request.serverObservedMs
        )
        if let exempt = evaluateFailureOrExemptEvent(
            state: normalized,
            clock: clock,
            event: request.event
        ) {
            return exempt
        }
        let entitlement = resolveEntitlement(
            ctx: request.entitlement,
            effectiveNowMs: clock.effectiveNowMs
        )
        if entitlement.hasUnlimitedImmersion {
            let clearedPause = QuotaRingBufferState(
                entries: normalized.entries,
                lastObservedServerMs: normalized.lastObservedServerMs,
                pausedBacklogItemIds: [],
                lastTappedPausedItemId: nil,
                checkoutDismissedInPauseWave: false
            )
            return buildDecision(
                outcome: .allowUnlimitedEntitled,
                reason: entitlement.reason,
                chargedUnits: 0,
                clock: clock,
                state: clearedPause,
                shouldPresentCheckout: false,
                showPausedGlyph: false,
                keepSourceText: false
            )
        }
        if request.event == .explicitImmersionIntentOnPaused {
            return evaluateExplicitIntentOnPaused(
                state: normalized,
                clock: clock,
                request: request
            )
        }
        let surface = request.event.countableSurface ?? .chatMessage
        return evaluateCountableAttempt(
            state: normalized,
            clock: clock,
            surface: surface,
            request: request
        )
    }

    public static func recordPauseCheckoutDismissal(
        _ state: QuotaRingBufferState
    ) -> QuotaRingBufferState {
        let dismissed = state.entries.count >= ImmersionQuotaPolicy.freeRollingQuotaLimit
        return QuotaRingBufferState(
            entries: state.entries,
            lastObservedServerMs: state.lastObservedServerMs,
            pausedBacklogItemIds: state.pausedBacklogItemIds,
            lastTappedPausedItemId: state.lastTappedPausedItemId,
            checkoutDismissedInPauseWave: dismissed
        )
    }

    public static func unlockAndDrainPausedBacklog(
        state: QuotaRingBufferState,
        entitlementContext: EntitlementEvaluationContext,
        deviceNowMs: Int64,
        serverObservedMs: Int64? = nil,
        visiblePausedItemIds: [String] = []
    ) -> QuotaBacklogUnlockResult {
        let (normalized, clock) = normalizeRingBuffer(
            state: state,
            deviceNowMs: deviceNowMs,
            serverObservedMs: serverObservedMs
        )
        let resolution = resolveEntitlement(
            ctx: entitlementContext,
            effectiveNowMs: clock.effectiveNowMs
        )
        guard resolution.hasUnlimitedImmersion else {
            return QuotaBacklogUnlockResult(
                unlocked: false,
                reason: resolution.reason,
                drainedItemIds: [],
                updatedState: normalized
            )
        }
        var seen: Set<String> = []
        var drained: [String] = []
        func appendUnique(_ id: String?) {
            guard let clean = sanitizeItemId(id), seen.insert(clean).inserted else { return }
            drained.append(clean)
        }
        appendUnique(normalized.lastTappedPausedItemId)
        for vis in visiblePausedItemIds { appendUnique(vis) }
        for back in normalized.pausedBacklogItemIds { appendUnique(back) }
        let cleared = QuotaRingBufferState(
            entries: normalized.entries,
            lastObservedServerMs: normalized.lastObservedServerMs,
            pausedBacklogItemIds: [],
            lastTappedPausedItemId: nil,
            checkoutDismissedInPauseWave: false
        )
        return QuotaBacklogUnlockResult(
            unlocked: true,
            reason: resolution.reason,
            drainedItemIds: drained,
            updatedState: cleared
        )
    }

    private static func isEntryExpired(_ entry: QuotaRingEntry, effectiveNowMs: Int64) -> Bool {
        effectiveNowMs >= entry.immersedAtMs
            && (effectiveNowMs - entry.immersedAtMs) >= ImmersionQuotaPolicy.rollingWindowMs
    }

    private static func nextSlotAvailableMs(_ entries: [QuotaRingEntry]) -> Int64? {
        guard entries.count >= ImmersionQuotaPolicy.freeRollingQuotaLimit,
            let oldest = entries.map(\.immersedAtMs).min()
        else { return nil }
        return oldest + ImmersionQuotaPolicy.rollingWindowMs
    }

    private static func evaluateFailureOrExemptEvent(
        state: QuotaRingBufferState,
        clock: EffectiveQuotaClock,
        event: ImmersionInteractionEvent
    ) -> QuotaEvaluationDecision? {
        if event == .missingOfflineModel || event == .translationFailure {
            return buildDecision(
                outcome: .honestModelOrFailureNotice,
                reason: event.rawValue,
                chargedUnits: 0,
                clock: clock,
                state: state,
                shouldPresentCheckout: false,
                showPausedGlyph: false,
                keepSourceText: true
            )
        }
        let exemptReason: String? =
            switch event {
            case .rerenderExisting: "exempt_rerender_existing"
            case .audioPlaybackTap: "exempt_audio_playback"
            case .pronunciationTap: "exempt_pronunciation_tap"
            case .holdToRevealNative: "exempt_hold_to_reveal"
            case .scriptRomanizationToggle: "exempt_script_toggle"
            case .shallowDeepToggleExisting: "exempt_shallow_deep_toggle"
            case .liveComposerLensPreview: "exempt_live_composer_lens"
            case .cannedMePromptOrReceipt: "exempt_canned_me_prompt"
            case .alreadyInTargetLanguage: "exempt_already_target_language"
            case .historyImportOrScroll: "exempt_history_import_or_scroll"
            case .grammarZoomExistingOrResting: "exempt_grammar_zoom"
            default: nil
            }
        guard let exemptReason else { return nil }
        return buildDecision(
            outcome: .allowFreeExempt,
            reason: exemptReason,
            chargedUnits: 0,
            clock: clock,
            state: state,
            shouldPresentCheckout: false,
            showPausedGlyph: false,
            keepSourceText: false
        )
    }

    private static func evaluateExplicitIntentOnPaused(
        state: QuotaRingBufferState,
        clock: EffectiveQuotaClock,
        request: QuotaEvaluationRequest
    ) -> QuotaEvaluationDecision {
        let cleanId = sanitizeItemId(request.itemId)
        if let cleanId, state.entries.contains(where: { $0.itemId == cleanId }) {
            return buildDecision(
                outcome: .allowAlreadyCounted,
                reason: "already_counted_in_window",
                chargedUnits: 0,
                clock: clock,
                state: state,
                shouldPresentCheckout: false,
                showPausedGlyph: false,
                keepSourceText: false
            )
        }
        if let cleanId, state.entries.count < ImmersionQuotaPolicy.freeRollingQuotaLimit {
            let added = QuotaRingEntry(
                itemId: cleanId,
                surface: .chatMessage,
                immersedAtMs: clock.effectiveNowMs
            )
            let nextState = QuotaRingBufferState(
                entries: state.entries + [added],
                lastObservedServerMs: state.lastObservedServerMs,
                pausedBacklogItemIds: state.pausedBacklogItemIds.filter { $0 != cleanId },
                lastTappedPausedItemId: nil,
                checkoutDismissedInPauseWave: state.checkoutDismissedInPauseWave
            )
            return buildDecision(
                outcome: .allowAndCount,
                reason: "reopened_slot_counted_on_tap",
                chargedUnits: 1,
                clock: clock,
                state: nextState,
                shouldPresentCheckout: false,
                showPausedGlyph: false,
                keepSourceText: false
            )
        }
        return buildPausedOrCheckoutDecision(
            state: state,
            clock: clock,
            cleanId: cleanId,
            explicitPull: true,
            bypassSuppression: request.bypassPauseWaveSuppression
        )
    }

    private static func evaluateCountableAttempt(
        state: QuotaRingBufferState,
        clock: EffectiveQuotaClock,
        surface: ImmersionCountableSurface,
        request: QuotaEvaluationRequest
    ) -> QuotaEvaluationDecision {
        guard let cleanId = sanitizeItemId(request.itemId) else {
            return buildDecision(
                outcome: .honestModelOrFailureNotice,
                reason: "invalid_item_id",
                chargedUnits: 0,
                clock: clock,
                state: state,
                shouldPresentCheckout: false,
                showPausedGlyph: false,
                keepSourceText: true
            )
        }
        if state.entries.contains(where: { $0.itemId == cleanId }) {
            return buildDecision(
                outcome: .allowAlreadyCounted,
                reason: "already_counted_in_window",
                chargedUnits: 0,
                clock: clock,
                state: state,
                shouldPresentCheckout: false,
                showPausedGlyph: false,
                keepSourceText: false
            )
        }
        if state.entries.count < ImmersionQuotaPolicy.freeRollingQuotaLimit {
            let added = QuotaRingEntry(
                itemId: cleanId,
                surface: surface,
                immersedAtMs: clock.effectiveNowMs
            )
            let nextState = QuotaRingBufferState(
                entries: state.entries + [added],
                lastObservedServerMs: state.lastObservedServerMs,
                pausedBacklogItemIds: state.pausedBacklogItemIds.filter { $0 != cleanId },
                lastTappedPausedItemId: state.lastTappedPausedItemId,
                checkoutDismissedInPauseWave: state.checkoutDismissedInPauseWave
            )
            return buildDecision(
                outcome: .allowAndCount,
                reason: "counted_unique_\(surface.rawValue)",
                chargedUnits: 1,
                clock: clock,
                state: nextState,
                shouldPresentCheckout: false,
                showPausedGlyph: false,
                keepSourceText: false
            )
        }
        let inherentExplicit = (surface == .photoOcr || surface == .browserPage)
        return buildPausedOrCheckoutDecision(
            state: state,
            clock: clock,
            cleanId: cleanId,
            explicitPull: request.isExplicitUserIntent || inherentExplicit,
            bypassSuppression: request.bypassPauseWaveSuppression
        )
    }

    private static func buildPausedOrCheckoutDecision(
        state: QuotaRingBufferState,
        clock: EffectiveQuotaClock,
        cleanId: String?,
        explicitPull: Bool,
        bypassSuppression: Bool
    ) -> QuotaEvaluationDecision {
        let nextBacklog: [String]
        if let cleanId, !state.pausedBacklogItemIds.contains(cleanId) {
            nextBacklog = Array(
                (state.pausedBacklogItemIds + [cleanId])
                    .prefix(ImmersionQuotaPolicy.maxPausedBacklogItems)
            )
        } else {
            nextBacklog = state.pausedBacklogItemIds
        }
        let nextTapped = (explicitPull && cleanId != nil) ? cleanId : state.lastTappedPausedItemId
        let nextState = QuotaRingBufferState(
            entries: state.entries,
            lastObservedServerMs: state.lastObservedServerMs,
            pausedBacklogItemIds: nextBacklog,
            lastTappedPausedItemId: nextTapped,
            checkoutDismissedInPauseWave: state.checkoutDismissedInPauseWave
        )
        if !explicitPull {
            return buildDecision(
                outcome: .silentPause,
                reason: "quota_100_reached_silent_pause",
                chargedUnits: 0,
                clock: clock,
                state: nextState,
                shouldPresentCheckout: false,
                showPausedGlyph: nextState.checkoutDismissedInPauseWave,
                keepSourceText: true
            )
        }
        if !nextState.checkoutDismissedInPauseWave || bypassSuppression {
            return buildDecision(
                outcome: .openPrefetchedCheckout,
                reason: "paused_explicit_intent_checkout",
                chargedUnits: 0,
                clock: clock,
                state: nextState,
                shouldPresentCheckout: true,
                showPausedGlyph: nextState.checkoutDismissedInPauseWave,
                keepSourceText: true
            )
        }
        return buildDecision(
            outcome: .silentPause,
            reason: "paused_checkout_already_dismissed_in_wave",
            chargedUnits: 0,
            clock: clock,
            state: nextState,
            shouldPresentCheckout: false,
            showPausedGlyph: true,
            keepSourceText: true
        )
    }

    private static func buildDecision(
        outcome: QuotaEvaluationOutcome,
        reason: String,
        chargedUnits: Int,
        clock: EffectiveQuotaClock,
        state: QuotaRingBufferState,
        shouldPresentCheckout: Bool,
        showPausedGlyph: Bool,
        keepSourceText: Bool
    ) -> QuotaEvaluationDecision {
        let used = state.entries.count
        let rem = max(0, ImmersionQuotaPolicy.freeRollingQuotaLimit - used)
        return QuotaEvaluationDecision(
            outcome: outcome,
            reason: reason,
            chargedUnits: chargedUnits,
            usedInWindow: used,
            remainingFreeInWindow: rem,
            nextSlotAvailableAtMs: nextSlotAvailableMs(state.entries),
            effectiveNowMs: clock.effectiveNowMs,
            rollbackClamped: clock.rollbackClamped,
            showVisibleMeter: ImmersionQuotaPolicy.showVisibleMeter,
            shouldPresentCheckoutSheet: shouldPresentCheckout,
            showSubtlePausedGlyph: showPausedGlyph,
            showFakeFailureOrMissingModelCopy: false,
            keepReadableInSourceLanguage: keepSourceText,
            updatedState: state
        )
    }
}
