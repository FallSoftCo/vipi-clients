package co.fallsoft.vipi.alonetime

import co.fallsoft.vipi.etiquette.DeferredThreadStateMachine
import co.fallsoft.vipi.etiquette.LocalRoutineEngine
import co.fallsoft.vipi.etiquette.LocalRoutineException
import co.fallsoft.vipi.etiquette.LocalRoutineExceptionKind
import co.fallsoft.vipi.etiquette.LocalRoutineSchedule
import co.fallsoft.vipi.etiquette.VipiTownVibe
import co.fallsoft.vipi.etiquette.VipiTownZone
import kotlin.math.max
import kotlin.math.min

/**
 * Pure deterministic state for an Alone Time session across manual toggles, [LocalRoutineEngine]
 * scheduled activation, `"Quick check (5 min)"` temporary passes, guilt-free 1-tap early exits, and
 * post-window reflection.
 */
data class AloneTimeSessionState(
    val phase: AloneTimePhase = AloneTimePhase.INACTIVE,
    val source: AloneTimeActivationSource = AloneTimeActivationSource.NONE,
    val zone: VipiTownZone = VipiTownZone.HOME,
    val vibe: VipiTownVibe = VipiTownVibe.QUIET,
    val sessionStartedAtMs: Long? = null,
    val sessionEndsAtMs: Long? = null,
    val quickCheckEndsAtMs: Long? = null,
    val quickChecksUsedInWindow: Int = 0,
    val cooldownEndsAtMs: Long? = null,
    val dismissedRoutineHoldEndsAtMs: Long? = null,
    val driftCountInWindow: Int = 0,
    val pendingUnwindJournalOffer: Boolean = false,
) {
    /** Scheduled 5-minute calm anchor ping timestamp while a quick-check pass is active. */
    val anchorPingAtMs: Long?
        get() = if (phase == AloneTimePhase.QUICK_CHECK_PASS) quickCheckEndsAtMs else null
}

/** Deterministic lifecycle events processed by [AloneTimeSessionEngine]. */
sealed interface AloneTimeSessionEvent {
    data class ManualStart(
        val nowMs: Long,
        val durationMs: Long = AloneTimeConstants.DEFAULT_MANUAL_DURATION_MS,
        val zone: VipiTownZone = VipiTownZone.HOME,
        val vibe: VipiTownVibe = VipiTownVibe.QUIET,
    ) : AloneTimeSessionEvent

    data class SyncWithLocalRoutine(
        val nowMs: Long,
        val schedule: LocalRoutineSchedule,
        val autoActivateOnAlertHold: Boolean = true,
    ) : AloneTimeSessionEvent

    data class RecordDriftDetected(val nowMs: Long) : AloneTimeSessionEvent

    data class RequestQuickCheckPass(val nowMs: Long) : AloneTimeSessionEvent

    data class AdvanceClock(
        val nowMs: Long,
        val enableEndWindowReflection: Boolean = true,
    ) : AloneTimeSessionEvent

    data class ResumeFromReflection(val nowMs: Long) : AloneTimeSessionEvent

    data class CompleteReflection(val nowMs: Long) : AloneTimeSessionEvent

    data class EarlyExitOneTap(
        val nowMs: Long,
        val cooldownDurationMs: Long = AloneTimeConstants.EARLY_EXIT_AUTO_COOLDOWN_MS,
    ) : AloneTimeSessionEvent

    data object AccountSignedOutOrErased : AloneTimeSessionEvent
}

/**
 * Pure state machine driving Alone Time session lifecycle and bidirectional projection onto the
 * unified [LocalRoutineSchedule] (zero duplicate routine engines).
 */
object AloneTimeSessionEngine {
    fun shouldStripVaultKindFromBackup(vaultKind: String): Boolean =
        vaultKind in AloneTimeConstants.HISTORY_BACKUP_STRIPPED_VAULT_KINDS ||
            DeferredThreadStateMachine.shouldStripVaultKindFromBackup(vaultKind)

    fun step(state: AloneTimeSessionState, event: AloneTimeSessionEvent): AloneTimeSessionState =
        when (event) {
            is AloneTimeSessionEvent.ManualStart -> handleManualStart(state, event)
            is AloneTimeSessionEvent.SyncWithLocalRoutine -> handleRoutineSync(state, event)
            is AloneTimeSessionEvent.RecordDriftDetected ->
                if (state.phase == AloneTimePhase.ACTIVE) {
                    state.copy(driftCountInWindow = state.driftCountInWindow + 1)
                } else {
                    state
                }
            is AloneTimeSessionEvent.RequestQuickCheckPass ->
                handleQuickCheckRequest(state, event.nowMs)
            is AloneTimeSessionEvent.AdvanceClock ->
                handleAdvanceClock(state, event.nowMs, event.enableEndWindowReflection)
            is AloneTimeSessionEvent.ResumeFromReflection ->
                handleResumeFromReflection(state, event.nowMs)
            is AloneTimeSessionEvent.CompleteReflection ->
                if (state.phase == AloneTimePhase.RE_ENTRY_REFLECTION) {
                    resetToInactive(state.dismissedRoutineHoldEndsAtMs)
                } else {
                    state
                }
            is AloneTimeSessionEvent.EarlyExitOneTap ->
                handleEarlyExit(state, event.nowMs, event.cooldownDurationMs)
            AloneTimeSessionEvent.AccountSignedOutOrErased -> AloneTimeSessionState()
        }

    private fun handleManualStart(
        state: AloneTimeSessionState,
        event: AloneTimeSessionEvent.ManualStart,
    ): AloneTimeSessionState {
        val clampedDuration =
            event.durationMs.coerceIn(
                AloneTimeConstants.MIN_SESSION_DURATION_MS,
                AloneTimeConstants.MAX_SESSION_DURATION_MS,
            )
        return AloneTimeSessionState(
            phase = AloneTimePhase.ACTIVE,
            source = AloneTimeActivationSource.MANUAL,
            zone = event.zone,
            vibe = event.vibe,
            sessionStartedAtMs = event.nowMs,
            sessionEndsAtMs = event.nowMs + clampedDuration,
            quickCheckEndsAtMs = null,
            quickChecksUsedInWindow = 0,
            cooldownEndsAtMs = null,
            dismissedRoutineHoldEndsAtMs = state.dismissedRoutineHoldEndsAtMs,
            driftCountInWindow = 0,
            pendingUnwindJournalOffer = false,
        )
    }

    private fun handleRoutineSync(
        state: AloneTimeSessionState,
        event: AloneTimeSessionEvent.SyncWithLocalRoutine,
    ): AloneTimeSessionState {
        val advanced = handleAdvanceClock(state, event.nowMs, enableEndWindowReflection = true)
        if (advanced.phase != AloneTimePhase.INACTIVE || !event.autoActivateOnAlertHold) {
            return advanced
        }
        val eval = LocalRoutineEngine.evaluate(event.schedule, event.nowMs)
        val holdEnd = eval.holdEndsAtMs
        if (!eval.isAlertHolding || holdEnd == null || holdEnd <= event.nowMs) {
            return advanced
        }
        val dismissedEnd = advanced.dismissedRoutineHoldEndsAtMs
        if (dismissedEnd != null && holdEnd <= dismissedEnd) {
            return advanced
        }
        return AloneTimeSessionState(
            phase = AloneTimePhase.ACTIVE,
            source = AloneTimeActivationSource.SCHEDULED_ROUTINE,
            zone = eval.zone,
            vibe = eval.vibe,
            sessionStartedAtMs = event.nowMs,
            sessionEndsAtMs = holdEnd,
            quickCheckEndsAtMs = null,
            quickChecksUsedInWindow = 0,
            cooldownEndsAtMs = null,
            dismissedRoutineHoldEndsAtMs = null,
            driftCountInWindow = 0,
            pendingUnwindJournalOffer = false,
        )
    }

    private fun handleQuickCheckRequest(
        state: AloneTimeSessionState,
        nowMs: Long,
    ): AloneTimeSessionState {
        if (state.phase != AloneTimePhase.ACTIVE) return state
        val sessionEnd = state.sessionEndsAtMs ?: return state
        if (nowMs >= sessionEnd) {
            return transitionToNaturalWindowEnd(state, enableEndWindowReflection = true)
        }
        if (state.quickChecksUsedInWindow >= AloneTimeConstants.MAX_QUICK_CHECK_PASSES_PER_WINDOW) {
            return state.copy(
                phase = AloneTimePhase.RE_ENTRY_REFLECTION,
                quickCheckEndsAtMs = null,
                pendingUnwindJournalOffer = false,
            )
        }
        val passEnd = min(nowMs + AloneTimeConstants.QUICK_CHECK_PASS_DURATION_MS, sessionEnd)
        return state.copy(
            phase = AloneTimePhase.QUICK_CHECK_PASS,
            quickCheckEndsAtMs = passEnd,
            quickChecksUsedInWindow = state.quickChecksUsedInWindow + 1,
        )
    }

    private fun handleAdvanceClock(
        state: AloneTimeSessionState,
        nowMs: Long,
        enableEndWindowReflection: Boolean,
    ): AloneTimeSessionState =
        when (state.phase) {
            AloneTimePhase.INACTIVE,
            AloneTimePhase.RE_ENTRY_REFLECTION -> state
            AloneTimePhase.COOLDOWN -> {
                val cdEnd = state.cooldownEndsAtMs
                if (cdEnd == null || nowMs >= cdEnd) {
                    resetToInactive(state.dismissedRoutineHoldEndsAtMs)
                } else {
                    state
                }
            }
            AloneTimePhase.ACTIVE -> {
                val sessionEnd = state.sessionEndsAtMs
                if (sessionEnd != null && nowMs >= sessionEnd) {
                    transitionToNaturalWindowEnd(state, enableEndWindowReflection)
                } else {
                    state
                }
            }
            AloneTimePhase.QUICK_CHECK_PASS -> {
                val sessionEnd = state.sessionEndsAtMs
                val passEnd = state.quickCheckEndsAtMs
                when {
                    sessionEnd != null && nowMs >= sessionEnd ->
                        transitionToNaturalWindowEnd(state, enableEndWindowReflection)
                    passEnd != null && nowMs >= passEnd ->
                        state.copy(
                            phase = AloneTimePhase.ACTIVE,
                            quickCheckEndsAtMs = null,
                        )
                    else -> state
                }
            }
        }

    private fun handleResumeFromReflection(
        state: AloneTimeSessionState,
        nowMs: Long,
    ): AloneTimeSessionState {
        if (state.phase != AloneTimePhase.RE_ENTRY_REFLECTION) return state
        val sessionEnd = state.sessionEndsAtMs
        return if (sessionEnd != null && nowMs < sessionEnd && !state.pendingUnwindJournalOffer) {
            state.copy(
                phase = AloneTimePhase.ACTIVE,
                pendingUnwindJournalOffer = false,
            )
        } else {
            resetToInactive(state.dismissedRoutineHoldEndsAtMs)
        }
    }

    private fun handleEarlyExit(
        state: AloneTimeSessionState,
        nowMs: Long,
        cooldownDurationMs: Long,
    ): AloneTimeSessionState {
        if (!state.phase.isSanctuaryActive) return state
        val nextDismissedRoutineEnd =
            if (state.source == AloneTimeActivationSource.SCHEDULED_ROUTINE) {
                max(state.sessionEndsAtMs ?: 0L, state.dismissedRoutineHoldEndsAtMs ?: 0L).takeIf {
                    it > 0L
                }
            } else {
                state.dismissedRoutineHoldEndsAtMs
            }
        if (cooldownDurationMs <= 0L) {
            return resetToInactive(nextDismissedRoutineEnd)
        }
        return AloneTimeSessionState(
            phase = AloneTimePhase.COOLDOWN,
            source = AloneTimeActivationSource.NONE,
            zone = VipiTownZone.HOME,
            vibe = VipiTownVibe.RELAXED,
            sessionStartedAtMs = null,
            sessionEndsAtMs = null,
            quickCheckEndsAtMs = null,
            quickChecksUsedInWindow = 0,
            cooldownEndsAtMs = nowMs + cooldownDurationMs,
            dismissedRoutineHoldEndsAtMs = nextDismissedRoutineEnd,
            driftCountInWindow = 0,
            pendingUnwindJournalOffer = false,
        )
    }

    private fun transitionToNaturalWindowEnd(
        state: AloneTimeSessionState,
        enableEndWindowReflection: Boolean,
    ): AloneTimeSessionState {
        if (!enableEndWindowReflection) {
            return resetToInactive(state.dismissedRoutineHoldEndsAtMs)
        }
        return state.copy(
            phase = AloneTimePhase.RE_ENTRY_REFLECTION,
            quickCheckEndsAtMs = null,
            driftCountInWindow = 0,
            pendingUnwindJournalOffer = true,
        )
    }

    private fun resetToInactive(dismissedRoutineHoldEndsAtMs: Long?): AloneTimeSessionState =
        AloneTimeSessionState(
            phase = AloneTimePhase.INACTIVE,
            source = AloneTimeActivationSource.NONE,
            zone = VipiTownZone.HOME,
            vibe = VipiTownVibe.RELAXED,
            dismissedRoutineHoldEndsAtMs = dismissedRoutineHoldEndsAtMs,
        )

    /**
     * Projects the live Alone Time session state onto [LocalRoutineSchedule] so
     * [LocalRoutineEngine] and `EtiquettePolicy` evaluate holds, chained windows, and 1-tap early
     * exits seamlessly.
     */
    fun projectOntoRoutineSchedule(
        schedule: LocalRoutineSchedule,
        state: AloneTimeSessionState,
        nowMs: Long,
    ): LocalRoutineSchedule {
        val sessionEnd = state.sessionEndsAtMs
        if (state.phase.holdsNonVipAlerts && sessionEnd != null && sessionEnd > nowMs) {
            return schedule.copy(
                exception =
                    LocalRoutineException(
                        kind = LocalRoutineExceptionKind.ALONE_TIME,
                        zone = state.zone,
                        vibe = state.vibe,
                        expiresAtMs = sessionEnd,
                    )
            )
        }
        val cleaned =
            if (schedule.exception?.kind == LocalRoutineExceptionKind.ALONE_TIME) {
                schedule.copy(exception = null)
            } else {
                schedule
            }
        val pauseUntil =
            max(
                state.cooldownEndsAtMs ?: 0L,
                state.dismissedRoutineHoldEndsAtMs ?: 0L,
            )
        if (pauseUntil > nowMs) {
            val baseEval = LocalRoutineEngine.evaluate(cleaned, nowMs)
            if (baseEval.isAlertHolding) {
                return cleaned.copy(
                    exception =
                        LocalRoutineException(
                            kind = LocalRoutineExceptionKind.PAUSE_ROUTINE,
                            zone = VipiTownZone.HOME,
                            vibe = VipiTownVibe.RELAXED,
                            expiresAtMs = pauseUntil,
                        )
                )
            }
        }
        return cleaned
    }
}
