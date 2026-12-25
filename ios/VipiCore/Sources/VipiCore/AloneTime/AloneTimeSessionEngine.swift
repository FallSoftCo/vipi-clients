import Foundation

/// Pure deterministic state for an Alone Time session across manual toggles, `LocalRoutineEngine`
/// scheduled activation, `"Quick check (5 min)"` temporary passes, guilt-free 1-tap early exits,
/// and post-window reflection.
public struct AloneTimeSessionState: Equatable, Hashable, Sendable {
    public let phase: AloneTimePhase
    public let source: AloneTimeActivationSource
    public let zone: VipiTownZone
    public let vibe: VipiTownVibe
    public let sessionStartedAtMs: Int64?
    public let sessionEndsAtMs: Int64?
    public let quickCheckEndsAtMs: Int64?
    public let quickChecksUsedInWindow: Int
    public let cooldownEndsAtMs: Int64?
    public let dismissedRoutineHoldEndsAtMs: Int64?
    public let driftCountInWindow: Int
    public let pendingUnwindJournalOffer: Bool

    public init(
        phase: AloneTimePhase = .inactive,
        source: AloneTimeActivationSource = .none,
        zone: VipiTownZone = .home,
        vibe: VipiTownVibe = .quiet,
        sessionStartedAtMs: Int64? = nil,
        sessionEndsAtMs: Int64? = nil,
        quickCheckEndsAtMs: Int64? = nil,
        quickChecksUsedInWindow: Int = 0,
        cooldownEndsAtMs: Int64? = nil,
        dismissedRoutineHoldEndsAtMs: Int64? = nil,
        driftCountInWindow: Int = 0,
        pendingUnwindJournalOffer: Bool = false
    ) {
        self.phase = phase
        self.source = source
        self.zone = zone
        self.vibe = vibe
        self.sessionStartedAtMs = sessionStartedAtMs
        self.sessionEndsAtMs = sessionEndsAtMs
        self.quickCheckEndsAtMs = quickCheckEndsAtMs
        self.quickChecksUsedInWindow = quickChecksUsedInWindow
        self.cooldownEndsAtMs = cooldownEndsAtMs
        self.dismissedRoutineHoldEndsAtMs = dismissedRoutineHoldEndsAtMs
        self.driftCountInWindow = driftCountInWindow
        self.pendingUnwindJournalOffer = pendingUnwindJournalOffer
    }

    /// Scheduled 5-minute calm anchor ping timestamp while a quick-check pass is active.
    public var anchorPingAtMs: Int64? {
        phase == .quickCheckPass ? quickCheckEndsAtMs : nil
    }
}

/// Deterministic lifecycle events processed by `AloneTimeSessionEngine`.
public enum AloneTimeSessionEvent: Equatable, Hashable, Sendable {
    case manualStart(
        nowMs: Int64,
        durationMs: Int64 = AloneTimeConstants.defaultManualDurationMs,
        zone: VipiTownZone = .home,
        vibe: VipiTownVibe = .quiet
    )
    case syncWithLocalRoutine(
        nowMs: Int64,
        schedule: LocalRoutineSchedule,
        autoActivateOnAlertHold: Bool = true
    )
    case recordDriftDetected(nowMs: Int64)
    case requestQuickCheckPass(nowMs: Int64)
    case advanceClock(nowMs: Int64, enableEndWindowReflection: Bool = true)
    case resumeFromReflection(nowMs: Int64)
    case completeReflection(nowMs: Int64)
    case earlyExitOneTap(
        nowMs: Int64,
        cooldownDurationMs: Int64 = AloneTimeConstants.earlyExitAutoCooldownMs
    )
    case accountSignedOutOrErased
}

/// Pure state machine driving Alone Time session lifecycle and bidirectional projection onto the
/// unified `LocalRoutineSchedule` (zero duplicate routine engines).
public enum AloneTimeSessionEngine: Sendable {
    public static func shouldStripVaultKindFromBackup(_ vaultKind: String) -> Bool {
        AloneTimeConstants.historyBackupStrippedVaultKinds.contains(vaultKind)
            || DeferredThreadStateMachine.shouldStripVaultKindFromBackup(vaultKind)
    }

    public static func step(
        state: AloneTimeSessionState,
        event: AloneTimeSessionEvent
    ) -> AloneTimeSessionState {
        switch event {
        case .manualStart(let nowMs, let durationMs, let zone, let vibe):
            return handleManualStart(
                state: state,
                nowMs: nowMs,
                durationMs: durationMs,
                zone: zone,
                vibe: vibe
            )
        case .syncWithLocalRoutine(let nowMs, let schedule, let autoActivate):
            return handleRoutineSync(
                state: state,
                nowMs: nowMs,
                schedule: schedule,
                autoActivateOnAlertHold: autoActivate
            )
        case .recordDriftDetected:
            guard state.phase == .active else { return state }
            return AloneTimeSessionState(
                phase: state.phase,
                source: state.source,
                zone: state.zone,
                vibe: state.vibe,
                sessionStartedAtMs: state.sessionStartedAtMs,
                sessionEndsAtMs: state.sessionEndsAtMs,
                quickCheckEndsAtMs: state.quickCheckEndsAtMs,
                quickChecksUsedInWindow: state.quickChecksUsedInWindow,
                cooldownEndsAtMs: state.cooldownEndsAtMs,
                dismissedRoutineHoldEndsAtMs: state.dismissedRoutineHoldEndsAtMs,
                driftCountInWindow: state.driftCountInWindow + 1,
                pendingUnwindJournalOffer: state.pendingUnwindJournalOffer
            )
        case .requestQuickCheckPass(let nowMs):
            return handleQuickCheckRequest(state: state, nowMs: nowMs)
        case .advanceClock(let nowMs, let enableReflection):
            return handleAdvanceClock(
                state: state,
                nowMs: nowMs,
                enableEndWindowReflection: enableReflection
            )
        case .resumeFromReflection(let nowMs):
            return handleResumeFromReflection(state: state, nowMs: nowMs)
        case .completeReflection:
            guard state.phase == .reEntryReflection else { return state }
            return resetToInactive(dismissedRoutineHoldEndsAtMs: state.dismissedRoutineHoldEndsAtMs)
        case .earlyExitOneTap(let nowMs, let cooldownDurationMs):
            return handleEarlyExit(
                state: state,
                nowMs: nowMs,
                cooldownDurationMs: cooldownDurationMs
            )
        case .accountSignedOutOrErased:
            return AloneTimeSessionState()
        }
    }

    private static func handleManualStart(
        state: AloneTimeSessionState,
        nowMs: Int64,
        durationMs: Int64,
        zone: VipiTownZone,
        vibe: VipiTownVibe
    ) -> AloneTimeSessionState {
        let clampedDuration = min(
            max(durationMs, AloneTimeConstants.minSessionDurationMs),
            AloneTimeConstants.maxSessionDurationMs
        )
        return AloneTimeSessionState(
            phase: .active,
            source: .manual,
            zone: zone,
            vibe: vibe,
            sessionStartedAtMs: nowMs,
            sessionEndsAtMs: nowMs + clampedDuration,
            quickCheckEndsAtMs: nil,
            quickChecksUsedInWindow: 0,
            cooldownEndsAtMs: nil,
            dismissedRoutineHoldEndsAtMs: state.dismissedRoutineHoldEndsAtMs,
            driftCountInWindow: 0,
            pendingUnwindJournalOffer: false
        )
    }

    private static func handleRoutineSync(
        state: AloneTimeSessionState,
        nowMs: Int64,
        schedule: LocalRoutineSchedule,
        autoActivateOnAlertHold: Bool
    ) -> AloneTimeSessionState {
        let advanced = handleAdvanceClock(state: state, nowMs: nowMs, enableEndWindowReflection: true)
        guard advanced.phase == .inactive, autoActivateOnAlertHold else {
            return advanced
        }
        let eval = LocalRoutineEngine.evaluate(schedule: schedule, nowMs: nowMs)
        guard eval.isAlertHolding, let holdEnd = eval.holdEndsAtMs, holdEnd > nowMs else {
            return advanced
        }
        if let dismissedEnd = advanced.dismissedRoutineHoldEndsAtMs, holdEnd <= dismissedEnd {
            return advanced
        }
        return AloneTimeSessionState(
            phase: .active,
            source: .scheduledRoutine,
            zone: eval.zone,
            vibe: eval.vibe,
            sessionStartedAtMs: nowMs,
            sessionEndsAtMs: holdEnd,
            quickCheckEndsAtMs: nil,
            quickChecksUsedInWindow: 0,
            cooldownEndsAtMs: nil,
            dismissedRoutineHoldEndsAtMs: nil,
            driftCountInWindow: 0,
            pendingUnwindJournalOffer: false
        )
    }

    private static func handleQuickCheckRequest(
        state: AloneTimeSessionState,
        nowMs: Int64
    ) -> AloneTimeSessionState {
        guard state.phase == .active, let sessionEnd = state.sessionEndsAtMs else {
            return state
        }
        if nowMs >= sessionEnd {
            return transitionToNaturalWindowEnd(state: state, enableEndWindowReflection: true)
        }
        if state.quickChecksUsedInWindow >= AloneTimeConstants.maxQuickCheckPassesPerWindow {
            return AloneTimeSessionState(
                phase: .reEntryReflection,
                source: state.source,
                zone: state.zone,
                vibe: state.vibe,
                sessionStartedAtMs: state.sessionStartedAtMs,
                sessionEndsAtMs: state.sessionEndsAtMs,
                quickCheckEndsAtMs: nil,
                quickChecksUsedInWindow: state.quickChecksUsedInWindow,
                cooldownEndsAtMs: state.cooldownEndsAtMs,
                dismissedRoutineHoldEndsAtMs: state.dismissedRoutineHoldEndsAtMs,
                driftCountInWindow: state.driftCountInWindow,
                pendingUnwindJournalOffer: false
            )
        }
        let passEnd = min(nowMs + AloneTimeConstants.quickCheckPassDurationMs, sessionEnd)
        return AloneTimeSessionState(
            phase: .quickCheckPass,
            source: state.source,
            zone: state.zone,
            vibe: state.vibe,
            sessionStartedAtMs: state.sessionStartedAtMs,
            sessionEndsAtMs: state.sessionEndsAtMs,
            quickCheckEndsAtMs: passEnd,
            quickChecksUsedInWindow: state.quickChecksUsedInWindow + 1,
            cooldownEndsAtMs: state.cooldownEndsAtMs,
            dismissedRoutineHoldEndsAtMs: state.dismissedRoutineHoldEndsAtMs,
            driftCountInWindow: state.driftCountInWindow,
            pendingUnwindJournalOffer: state.pendingUnwindJournalOffer
        )
    }

    private static func handleAdvanceClock(
        state: AloneTimeSessionState,
        nowMs: Int64,
        enableEndWindowReflection: Bool
    ) -> AloneTimeSessionState {
        switch state.phase {
        case .inactive, .reEntryReflection:
            return state
        case .cooldown:
            if let cdEnd = state.cooldownEndsAtMs, nowMs < cdEnd {
                return state
            }
            return resetToInactive(dismissedRoutineHoldEndsAtMs: state.dismissedRoutineHoldEndsAtMs)
        case .active:
            if let sessionEnd = state.sessionEndsAtMs, nowMs >= sessionEnd {
                return transitionToNaturalWindowEnd(
                    state: state,
                    enableEndWindowReflection: enableEndWindowReflection
                )
            }
            return state
        case .quickCheckPass:
            if let sessionEnd = state.sessionEndsAtMs, nowMs >= sessionEnd {
                return transitionToNaturalWindowEnd(
                    state: state,
                    enableEndWindowReflection: enableEndWindowReflection
                )
            }
            if let passEnd = state.quickCheckEndsAtMs, nowMs >= passEnd {
                return AloneTimeSessionState(
                    phase: .active,
                    source: state.source,
                    zone: state.zone,
                    vibe: state.vibe,
                    sessionStartedAtMs: state.sessionStartedAtMs,
                    sessionEndsAtMs: state.sessionEndsAtMs,
                    quickCheckEndsAtMs: nil,
                    quickChecksUsedInWindow: state.quickChecksUsedInWindow,
                    cooldownEndsAtMs: state.cooldownEndsAtMs,
                    dismissedRoutineHoldEndsAtMs: state.dismissedRoutineHoldEndsAtMs,
                    driftCountInWindow: state.driftCountInWindow,
                    pendingUnwindJournalOffer: state.pendingUnwindJournalOffer
                )
            }
            return state
        }
    }

    private static func handleResumeFromReflection(
        state: AloneTimeSessionState,
        nowMs: Int64
    ) -> AloneTimeSessionState {
        guard state.phase == .reEntryReflection else { return state }
        if let sessionEnd = state.sessionEndsAtMs, nowMs < sessionEnd, !state.pendingUnwindJournalOffer {
            return AloneTimeSessionState(
                phase: .active,
                source: state.source,
                zone: state.zone,
                vibe: state.vibe,
                sessionStartedAtMs: state.sessionStartedAtMs,
                sessionEndsAtMs: state.sessionEndsAtMs,
                quickCheckEndsAtMs: nil,
                quickChecksUsedInWindow: state.quickChecksUsedInWindow,
                cooldownEndsAtMs: state.cooldownEndsAtMs,
                dismissedRoutineHoldEndsAtMs: state.dismissedRoutineHoldEndsAtMs,
                driftCountInWindow: state.driftCountInWindow,
                pendingUnwindJournalOffer: false
            )
        }
        return resetToInactive(dismissedRoutineHoldEndsAtMs: state.dismissedRoutineHoldEndsAtMs)
    }

    private static func handleEarlyExit(
        state: AloneTimeSessionState,
        nowMs: Int64,
        cooldownDurationMs: Int64
    ) -> AloneTimeSessionState {
        guard state.phase.isSanctuaryActive else { return state }
        let nextDismissedRoutineEnd: Int64?
        if state.source == .scheduledRoutine {
            let maxDismissed = max(state.sessionEndsAtMs ?? 0, state.dismissedRoutineHoldEndsAtMs ?? 0)
            nextDismissedRoutineEnd = maxDismissed > 0 ? maxDismissed : nil
        } else {
            nextDismissedRoutineEnd = state.dismissedRoutineHoldEndsAtMs
        }
        if cooldownDurationMs <= 0 {
            return resetToInactive(dismissedRoutineHoldEndsAtMs: nextDismissedRoutineEnd)
        }
        return AloneTimeSessionState(
            phase: .cooldown,
            source: .none,
            zone: .home,
            vibe: .relaxed,
            sessionStartedAtMs: nil,
            sessionEndsAtMs: nil,
            quickCheckEndsAtMs: nil,
            quickChecksUsedInWindow: 0,
            cooldownEndsAtMs: nowMs + cooldownDurationMs,
            dismissedRoutineHoldEndsAtMs: nextDismissedRoutineEnd,
            driftCountInWindow: 0,
            pendingUnwindJournalOffer: false
        )
    }

    private static func transitionToNaturalWindowEnd(
        state: AloneTimeSessionState,
        enableEndWindowReflection: Bool
    ) -> AloneTimeSessionState {
        guard enableEndWindowReflection else {
            return resetToInactive(dismissedRoutineHoldEndsAtMs: state.dismissedRoutineHoldEndsAtMs)
        }
        return AloneTimeSessionState(
            phase: .reEntryReflection,
            source: state.source,
            zone: state.zone,
            vibe: state.vibe,
            sessionStartedAtMs: state.sessionStartedAtMs,
            sessionEndsAtMs: state.sessionEndsAtMs,
            quickCheckEndsAtMs: nil,
            quickChecksUsedInWindow: state.quickChecksUsedInWindow,
            cooldownEndsAtMs: state.cooldownEndsAtMs,
            dismissedRoutineHoldEndsAtMs: state.dismissedRoutineHoldEndsAtMs,
            driftCountInWindow: 0,
            pendingUnwindJournalOffer: true
        )
    }

    private static func resetToInactive(dismissedRoutineHoldEndsAtMs: Int64?) -> AloneTimeSessionState {
        AloneTimeSessionState(
            phase: .inactive,
            source: .none,
            zone: .home,
            vibe: .relaxed,
            dismissedRoutineHoldEndsAtMs: dismissedRoutineHoldEndsAtMs
        )
    }

    /// Projects the live Alone Time session state onto `LocalRoutineSchedule` so `LocalRoutineEngine`
    /// and `EtiquettePolicy` evaluate holds, chained windows, and 1-tap early exits seamlessly.
    public static func projectOntoRoutineSchedule(
        schedule: LocalRoutineSchedule,
        state: AloneTimeSessionState,
        nowMs: Int64
    ) -> LocalRoutineSchedule {
        if state.phase.holdsNonVipAlerts, let sessionEnd = state.sessionEndsAtMs, sessionEnd > nowMs {
            return LocalRoutineSchedule(
                tz: schedule.tz,
                blocks: schedule.blocks,
                shareRoutineHint: schedule.shareRoutineHint,
                serverQuietWindowEnabled: schedule.serverQuietWindowEnabled,
                exception: LocalRoutineException(
                    kind: .aloneTime,
                    zone: state.zone,
                    vibe: state.vibe,
                    expiresAtMs: sessionEnd
                )
            )
        }
        let cleaned: LocalRoutineSchedule
        if schedule.exception?.kind == .aloneTime {
            cleaned = LocalRoutineSchedule(
                tz: schedule.tz,
                blocks: schedule.blocks,
                shareRoutineHint: schedule.shareRoutineHint,
                serverQuietWindowEnabled: schedule.serverQuietWindowEnabled,
                exception: nil
            )
        } else {
            cleaned = schedule
        }
        let pauseUntil = max(state.cooldownEndsAtMs ?? 0, state.dismissedRoutineHoldEndsAtMs ?? 0)
        if pauseUntil > nowMs {
            let baseEval = LocalRoutineEngine.evaluate(schedule: cleaned, nowMs: nowMs)
            if baseEval.isAlertHolding {
                return LocalRoutineSchedule(
                    tz: cleaned.tz,
                    blocks: cleaned.blocks,
                    shareRoutineHint: cleaned.shareRoutineHint,
                    serverQuietWindowEnabled: cleaned.serverQuietWindowEnabled,
                    exception: LocalRoutineException(
                        kind: .pauseRoutine,
                        zone: .home,
                        vibe: .relaxed,
                        expiresAtMs: pauseUntil
                    )
                )
            }
        }
        return cleaned
    }
}
