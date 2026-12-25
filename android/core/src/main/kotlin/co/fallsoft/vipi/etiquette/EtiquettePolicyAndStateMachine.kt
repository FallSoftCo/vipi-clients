package co.fallsoft.vipi.etiquette

import co.fallsoft.vipi.chat.CallMePayload
import kotlin.math.max

/** Receiver account lifecycle state for fail-closed notification policy evaluation. */
enum class EtiquetteAccountState(val wireName: String) {
    ACTIVE("active"),
    SIGNED_OUT("signed_out"),
    ERASING("erasing"),
    DEVICE_REPLACED("device_replaced");

    companion object {
        fun fromWire(raw: String?): EtiquetteAccountState =
            entries.firstOrNull { it.wireName == raw } ?: SIGNED_OUT
    }
}

/** Per-contact downtime rule configured on Contact Profile Sheet (`etiquette-contact-policy`). */
enum class ContactEtiquetteOverride(val wireName: String) {
    DEFAULT("default"),
    VIP("vip"),
    QUIET("quiet");

    companion object {
        fun fromWire(raw: String?): ContactEtiquetteOverride =
            entries.firstOrNull { it.wireName == raw } ?: DEFAULT
    }
}

/** Authoritative receiver delivery action emitted by [EtiquettePolicy.resolve]. */
enum class EtiquetteDecisionAction(val wireName: String) {
    DROP("drop"),
    SILENT("silent"),
    SUPPRESS("suppress"),
    GATE("gate"),
    DEFER("defer"),
    NORMAL("normal"),
}

/** Sound selection resolved by [EtiquettePolicy.resolve]. */
enum class EtiquetteSoundDecision(val wireName: String) {
    NONE("none"),
    DEFAULT("default"),
    CUSTOM_OR_DEFAULT("custom_or_default"),
}

/** OS interruption level (Vipi NEVER uses `time_sensitive` for text messages). */
enum class EtiquetteInterruptionLevel(val wireName: String) {
    PASSIVE("passive"),
    ACTIVE("active"),
}

/** Full input vector for [EtiquettePolicy.resolve]. */
data class EtiquettePolicyInput(
    val nowMs: Long,
    val createdAtMs: Long,
    val accountState: EtiquetteAccountState = EtiquetteAccountState.ACTIVE,
    val isBlocked: Boolean = false,
    val hasUnreviewedIdentityChange: Boolean = false,
    val isNonTimelineControl: Boolean = false,
    val isChatMuted: Boolean = false,
    val isTrusted: Boolean = true,
    val isGuestPeer: Boolean = false,
    val osFocusActive: Boolean = false,
    val contactOverride: ContactEtiquetteOverride = ContactEtiquetteOverride.DEFAULT,
    val vipUrgentOnly: Boolean = false,
    val globalUrgentKnockEnabled: Boolean = false,
    val lastUrgentKnockAtMs: Long? = null,
    val receiverSchedule: LocalRoutineSchedule? = null,
    val senderMode: EtiquetteMode = EtiquetteMode.STANDARD,
    val senderDeliverAtMs: Long? = null,
    val isRepeatedBurst: Boolean = false,
    val allowCustomSound: Boolean = true,
    val senderBurstHoldSec: Int? = null,
    val existingBurstStartedAtMs: Long? = null,
    val existingBurstFireAtMs: Long? = null,
    val existingBurstCapAtMs: Long? = null,
    val receiverEtiquetteMode: GroupEtiquettePreferenceMode = GroupEtiquettePreferenceMode.DEFAULT,
    val receiverBurstHoldSec: Int? = null,
)

/** Authoritative decision returned by [EtiquettePolicy.resolve]. */
data class EtiquettePolicyDecision(
    val action: EtiquetteDecisionAction,
    val reason: String,
    val deliverAlertAtMs: Long?,
    val sound: EtiquetteSoundDecision,
    val interruption: EtiquetteInterruptionLevel,
    val isUrgentKnock: Boolean,
    val recordUrgentKnockAtMs: Long?,
    val senderSeesHoldStatus: Boolean,
)

/**
 * Single pure cross-platform receiver sovereignty policy engine (`EtiquettePolicy.resolve`).
 *
 * Core invariant: Senders can make a message quieter; only the receiver can allow it to be louder
 * than their own routine. Receiver-routine holds after normal sends NEVER reveal hold status to the
 * sender.
 */
object EtiquettePolicy {
    val URGENT_KNOCK_COOLDOWN_MS: Long = CallMePayload.URGENT_COOLDOWN_MS

    fun isUrgentKnockEligible(
        nowMs: Long,
        contactOverride: ContactEtiquetteOverride,
        globalUrgentKnockEnabled: Boolean,
        lastUrgentKnockAtMs: Long?,
    ): Boolean {
        if (!globalUrgentKnockEnabled || contactOverride != ContactEtiquetteOverride.VIP) {
            return false
        }
        return lastUrgentKnockAtMs == null ||
            (nowMs - lastUrgentKnockAtMs) >= URGENT_KNOCK_COOLDOWN_MS
    }

    fun resolve(input: EtiquettePolicyInput): EtiquettePolicyDecision {
        evaluateHardGates(input)?.let {
            return it
        }

        val routineNow =
            input.receiverSchedule?.let { LocalRoutineEngine.evaluate(it, input.nowMs) }
        val routineHoldEndNow =
            if (routineNow?.isAlertHolding == true) routineNow.holdEndsAtMs else null
        val clampedSenderDefer =
            input.senderDeliverAtMs?.coerceIn(
                input.createdAtMs,
                input.createdAtMs + EtiquettePayload.MAX_DEFER_HORIZON_MS,
            )

        if (!input.isTrusted || input.isGuestPeer) {
            return resolveUntrustedGate(input, routineHoldEndNow, clampedSenderDefer)
        }
        if (input.contactOverride == ContactEtiquetteOverride.QUIET) {
            return quietDecision(EtiquetteDecisionAction.SILENT, "contact_override_quiet")
        }
        if (input.receiverEtiquetteMode == GroupEtiquettePreferenceMode.SILENT) {
            return quietDecision(EtiquetteDecisionAction.SILENT, "receiver_etiquette_silent")
        }

        val senderTaggedHold =
            input.senderMode == EtiquetteMode.SILENT ||
                input.senderMode == EtiquetteMode.DEFER ||
                input.senderMode == EtiquetteMode.HOLD_BURST
        val resolvedSound =
            when {
                input.isRepeatedBurst -> EtiquetteSoundDecision.NONE
                input.allowCustomSound -> EtiquetteSoundDecision.CUSTOM_OR_DEFAULT
                else -> EtiquetteSoundDecision.DEFAULT
            }

        if (input.contactOverride == ContactEtiquetteOverride.VIP) {
            return resolveVipContact(
                input = input,
                routineHoldEndNow = routineHoldEndNow,
                clampedSenderDefer = clampedSenderDefer,
                resolvedSound = resolvedSound,
                senderTaggedHold = senderTaggedHold,
            )
        }
        if (routineHoldEndNow != null && routineHoldEndNow > input.nowMs) {
            return resolveActiveReceiverRoutine(
                input = input,
                routineHoldEndNow = routineHoldEndNow,
                clampedSenderDefer = clampedSenderDefer,
                senderTaggedHold = senderTaggedHold,
            )
        }
        if (input.senderMode == EtiquetteMode.SILENT) {
            return quietDecision(
                EtiquetteDecisionAction.SILENT,
                "sender_silent",
                senderSeesHold = true,
            )
        }
        if (
            input.senderMode == EtiquetteMode.DEFER &&
                clampedSenderDefer != null &&
                clampedSenderDefer > input.nowMs
        ) {
            return resolveOpenReceiverSenderDefer(input, clampedSenderDefer)
        }
        if (
            input.senderMode == EtiquetteMode.HOLD_BURST ||
                input.receiverEtiquetteMode == GroupEtiquettePreferenceMode.HOLD_BURST
        ) {
            return resolveHoldBurstDecision(input, isVipSenderOverride = false)
        }
        return EtiquettePolicyDecision(
            action = EtiquetteDecisionAction.NORMAL,
            reason = "standard_alert",
            deliverAlertAtMs = null,
            sound = resolvedSound,
            interruption = EtiquetteInterruptionLevel.ACTIVE,
            isUrgentKnock = false,
            recordUrgentKnockAtMs = null,
            senderSeesHoldStatus = false,
        )
    }

    private fun evaluateHardGates(input: EtiquettePolicyInput): EtiquettePolicyDecision? =
        when {
            input.accountState != EtiquetteAccountState.ACTIVE ->
                quietDecision(EtiquetteDecisionAction.DROP, "account_inactive")
            input.isBlocked || input.hasUnreviewedIdentityChange ->
                quietDecision(EtiquetteDecisionAction.DROP, "blocked_or_identity_changed")
            input.isNonTimelineControl ->
                quietDecision(EtiquetteDecisionAction.SILENT, "non_timeline_control")
            input.isChatMuted -> quietDecision(EtiquetteDecisionAction.SUPPRESS, "chat_muted")
            else -> null
        }

    private fun resolveUntrustedGate(
        input: EtiquettePolicyInput,
        routineHoldEndNow: Long?,
        clampedSenderDefer: Long?,
    ): EtiquettePolicyDecision {
        val gatedDefer =
            when {
                input.senderMode == EtiquetteMode.SILENT -> null
                clampedSenderDefer != null && routineHoldEndNow != null ->
                    max(clampedSenderDefer, routineHoldEndNow)
                clampedSenderDefer != null && clampedSenderDefer > input.nowMs -> clampedSenderDefer
                else -> routineHoldEndNow
            }
        return EtiquettePolicyDecision(
            action = EtiquetteDecisionAction.GATE,
            reason = "untrusted_request_gated",
            deliverAlertAtMs = gatedDefer,
            sound = EtiquetteSoundDecision.NONE,
            interruption = EtiquetteInterruptionLevel.PASSIVE,
            isUrgentKnock = false,
            recordUrgentKnockAtMs = null,
            senderSeesHoldStatus = false,
        )
    }

    private fun resolveActiveReceiverRoutine(
        input: EtiquettePolicyInput,
        routineHoldEndNow: Long,
        clampedSenderDefer: Long?,
        senderTaggedHold: Boolean,
    ): EtiquettePolicyDecision {
        if (input.senderMode == EtiquetteMode.SILENT) {
            return quietDecision(
                EtiquetteDecisionAction.SILENT,
                "sender_silent",
                senderSeesHold = true,
            )
        }
        val targetAt =
            if (input.senderMode == EtiquetteMode.DEFER && clampedSenderDefer != null) {
                val allowedAtTarget =
                    input.receiverSchedule?.let {
                        LocalRoutineEngine.nextOpenAtOrAfter(it, clampedSenderDefer)
                    } ?: clampedSenderDefer
                max(routineHoldEndNow, max(clampedSenderDefer, allowedAtTarget))
            } else {
                routineHoldEndNow
            }
        val reason =
            when (input.senderMode) {
                EtiquetteMode.DEFER -> "sender_defer_extended_by_receiver_routine"
                EtiquetteMode.HOLD_BURST -> "hold_burst_extended_by_receiver_routine"
                else ->
                    if (input.receiverEtiquetteMode == GroupEtiquettePreferenceMode.HOLD_BURST) {
                        "hold_burst_extended_by_receiver_routine"
                    } else {
                        "receiver_routine_hold"
                    }
            }
        return EtiquettePolicyDecision(
            action = EtiquetteDecisionAction.DEFER,
            reason = reason,
            deliverAlertAtMs = targetAt,
            sound = EtiquetteSoundDecision.NONE,
            interruption = EtiquetteInterruptionLevel.PASSIVE,
            isUrgentKnock = false,
            recordUrgentKnockAtMs = null,
            senderSeesHoldStatus = senderTaggedHold,
        )
    }

    private fun resolveOpenReceiverSenderDefer(
        input: EtiquettePolicyInput,
        clampedSenderDefer: Long,
    ): EtiquettePolicyDecision {
        val allowedAtTarget =
            input.receiverSchedule?.let {
                LocalRoutineEngine.nextOpenAtOrAfter(it, clampedSenderDefer)
            } ?: clampedSenderDefer
        val finalDeliverAt = max(clampedSenderDefer, allowedAtTarget)
        val reason =
            if (finalDeliverAt > clampedSenderDefer) {
                "sender_defer_extended_by_receiver_routine"
            } else {
                "sender_defer"
            }
        return EtiquettePolicyDecision(
            action = EtiquetteDecisionAction.DEFER,
            reason = reason,
            deliverAlertAtMs = finalDeliverAt,
            sound = EtiquetteSoundDecision.NONE,
            interruption = EtiquetteInterruptionLevel.PASSIVE,
            isUrgentKnock = false,
            recordUrgentKnockAtMs = null,
            senderSeesHoldStatus = true,
        )
    }

    private fun resolveVipContact(
        input: EtiquettePolicyInput,
        routineHoldEndNow: Long?,
        clampedSenderDefer: Long?,
        resolvedSound: EtiquetteSoundDecision,
        senderTaggedHold: Boolean,
    ): EtiquettePolicyDecision {
        if (input.senderMode == EtiquetteMode.SILENT) {
            return quietDecision(
                EtiquetteDecisionAction.SILENT,
                "sender_silent",
                senderSeesHold = true,
            )
        }
        if (
            input.senderMode == EtiquetteMode.DEFER &&
                clampedSenderDefer != null &&
                clampedSenderDefer > input.nowMs
        ) {
            return EtiquettePolicyDecision(
                action = EtiquetteDecisionAction.DEFER,
                reason = "vip_sender_defer",
                deliverAlertAtMs = clampedSenderDefer,
                sound = EtiquetteSoundDecision.NONE,
                interruption = EtiquetteInterruptionLevel.PASSIVE,
                isUrgentKnock = false,
                recordUrgentKnockAtMs = null,
                senderSeesHoldStatus = true,
            )
        }
        if (input.senderMode == EtiquetteMode.HOLD_BURST) {
            return resolveHoldBurstDecision(input, isVipSenderOverride = true)
        }
        if (input.senderMode == EtiquetteMode.URGENT_KNOCK) {
            val granted =
                isUrgentKnockEligible(
                    nowMs = input.nowMs,
                    contactOverride = input.contactOverride,
                    globalUrgentKnockEnabled = input.globalUrgentKnockEnabled,
                    lastUrgentKnockAtMs = input.lastUrgentKnockAtMs,
                )
            if (granted) {
                return EtiquettePolicyDecision(
                    action = EtiquetteDecisionAction.NORMAL,
                    reason = "urgent_knock_breakthrough",
                    deliverAlertAtMs = null,
                    sound = resolvedSound,
                    interruption = EtiquetteInterruptionLevel.ACTIVE,
                    isUrgentKnock = true,
                    recordUrgentKnockAtMs = input.nowMs,
                    senderSeesHoldStatus = false,
                )
            }
            if (
                input.vipUrgentOnly && routineHoldEndNow != null && routineHoldEndNow > input.nowMs
            ) {
                return EtiquettePolicyDecision(
                    action = EtiquetteDecisionAction.DEFER,
                    reason = "urgent_knock_denied_routine_hold",
                    deliverAlertAtMs = routineHoldEndNow,
                    sound = EtiquetteSoundDecision.NONE,
                    interruption = EtiquetteInterruptionLevel.PASSIVE,
                    isUrgentKnock = false,
                    recordUrgentKnockAtMs = null,
                    senderSeesHoldStatus = false,
                )
            }
        }
        if (input.vipUrgentOnly && routineHoldEndNow != null && routineHoldEndNow > input.nowMs) {
            return EtiquettePolicyDecision(
                action = EtiquetteDecisionAction.DEFER,
                reason = "receiver_routine_hold",
                deliverAlertAtMs = routineHoldEndNow,
                sound = EtiquetteSoundDecision.NONE,
                interruption = EtiquetteInterruptionLevel.PASSIVE,
                isUrgentKnock = false,
                recordUrgentKnockAtMs = null,
                senderSeesHoldStatus = senderTaggedHold,
            )
        }
        val reason =
            if (routineHoldEndNow != null && routineHoldEndNow > input.nowMs) {
                "vip_routine_bypass"
            } else {
                "standard_alert"
            }
        return EtiquettePolicyDecision(
            action = EtiquetteDecisionAction.NORMAL,
            reason = reason,
            deliverAlertAtMs = null,
            sound = resolvedSound,
            interruption = EtiquetteInterruptionLevel.ACTIVE,
            isUrgentKnock = false,
            recordUrgentKnockAtMs = null,
            senderSeesHoldStatus = false,
        )
    }

    private fun resolveHoldBurstDecision(
        input: EtiquettePolicyInput,
        isVipSenderOverride: Boolean,
    ): EtiquettePolicyDecision {
        val sHold =
            if (input.senderMode == EtiquetteMode.HOLD_BURST) {
                HoldBurstCoalescer.clampHoldSeconds(input.senderBurstHoldSec)
            } else 0
        val rHold =
            if (input.receiverEtiquetteMode == GroupEtiquettePreferenceMode.HOLD_BURST) {
                HoldBurstCoalescer.clampHoldSeconds(input.receiverBurstHoldSec)
            } else 0
        val effectiveHoldSec =
            HoldBurstCoalescer.clampHoldSeconds(max(sHold, rHold).takeIf { it > 0 })
        val existingWindow =
            if (
                input.existingBurstStartedAtMs != null &&
                    input.existingBurstFireAtMs != null &&
                    input.existingBurstCapAtMs != null
            ) {
                HoldBurstWindowState(
                    burstStartedAtMs = input.existingBurstStartedAtMs,
                    burstCapAtMs = input.existingBurstCapAtMs,
                    fireAtMs = input.existingBurstFireAtMs,
                    holdSeconds = effectiveHoldSec,
                    messageIds = emptyList(),
                )
            } else {
                null
            }
        val step =
            HoldBurstCoalescer.scheduleOrCoalesce(
                existing = existingWindow,
                messageId = "policy-eval",
                nowMs = input.nowMs,
                requestedHoldSec = effectiveHoldSec,
                receiverSchedule = if (isVipSenderOverride) null else input.receiverSchedule,
            )
        val reason =
            when {
                isVipSenderOverride -> "vip_sender_hold_burst"
                step.overriddenByQuietWindow -> "hold_burst_extended_by_receiver_routine"
                input.senderMode == EtiquetteMode.HOLD_BURST -> "sender_hold_burst"
                else -> "receiver_hold_burst"
            }
        return EtiquettePolicyDecision(
            action = EtiquetteDecisionAction.DEFER,
            reason = reason,
            deliverAlertAtMs = step.releaseAtMs,
            sound = EtiquetteSoundDecision.NONE,
            interruption = EtiquetteInterruptionLevel.PASSIVE,
            isUrgentKnock = false,
            recordUrgentKnockAtMs = null,
            senderSeesHoldStatus = input.senderMode == EtiquetteMode.HOLD_BURST,
        )
    }

    private fun quietDecision(
        action: EtiquetteDecisionAction,
        reason: String,
        senderSeesHold: Boolean = false,
    ): EtiquettePolicyDecision =
        EtiquettePolicyDecision(
            action = action,
            reason = reason,
            deliverAlertAtMs = null,
            sound = EtiquetteSoundDecision.NONE,
            interruption = EtiquetteInterruptionLevel.PASSIVE,
            isUrgentKnock = false,
            recordUrgentKnockAtMs = null,
            senderSeesHoldStatus = senderSeesHold,
        )
}

/** Single held message entry persisted in `MessageVault` (`deferred-alert`). */
data class HeldDeferredMessage(
    val messageId: String,
    val releaseAtMs: Long,
)

/**
 * Pure deterministic `Held -> Released` thread unread, archive, and collapsed-alarm state.
 *
 * Keeps the unread dot hidden and the thread archived while messages are `HELD`, collapses bursts
 * (e.g., 12 messages) into at most 1 OS notification request per conversation, and enforces atomic
 * cancellation on early open, mute, block, identity change, message expiry, or account erasure.
 */
data class DeferredThreadState(
    val releasedUnreadCount: Int = 0,
    val manualUnread: Boolean = false,
    val archived: Boolean = false,
    val muted: Boolean = false,
    val heldMessages: List<HeldDeferredMessage> = emptyList(),
    val firedNotificationsCount: Int = 0,
    val lastCollapsedNotificationCount: Int = 0,
) {
    /** Visible unread count shown in Inbox (excludes still-held deferred messages). */
    val visibleUnreadCount: Int
        get() = releasedUnreadCount

    val showsUnreadDot: Boolean
        get() = visibleUnreadCount > 0 || manualUnread

    val appBadgeContribution: Int
        get() =
            when {
                muted || archived -> 0
                visibleUnreadCount > 0 -> visibleUnreadCount
                manualUnread -> 1
                else -> 0
            }

    /**
     * Single collapsed OS alarm timestamp for this conversation (`null` when muted or none held).
     */
    val pendingOsAlarmAtMs: Long?
        get() = if (muted) null else heldMessages.minOfOrNull { it.releaseAtMs }
}

/** Events processed by [DeferredThreadStateMachine]. */
sealed interface DeferredThreadEvent {
    data object IncomingControl : DeferredThreadEvent

    data class IncomingWhisper(val messageId: String) : DeferredThreadEvent

    data class IncomingImmediateAlert(val messageId: String) : DeferredThreadEvent

    data class IncomingDeferredHold(
        val messageId: String,
        val releaseAtMs: Long,
        val nowMs: Long,
    ) : DeferredThreadEvent

    data class AdvanceClock(
        val nowMs: Long,
        val isBlocked: Boolean = false,
        val hasUnreviewedIdentityChange: Boolean = false,
        val isAccountActive: Boolean = true,
    ) : DeferredThreadEvent

    data object OpenOrReadThread : DeferredThreadEvent

    data class DeleteOrExpireMessage(val messageId: String) : DeferredThreadEvent

    data class SetMuted(val muted: Boolean) : DeferredThreadEvent

    data object PeerBlockedOrIdentityChanged : DeferredThreadEvent

    data object PeerUntrusted : DeferredThreadEvent

    data object AccountSignedOutOrErased : DeferredThreadEvent

    data object ManualReleaseNow : DeferredThreadEvent
}

/** Pure state machine driving `Held -> Released` transitions and `.vipihistory` alarm stripping. */
object DeferredThreadStateMachine {
    val HISTORY_BACKUP_STRIPPED_VAULT_KINDS: Set<String> =
        setOf(
            "deferred-alert",
            "deferred-alert-meta",
            "peer-routine-hint",
            "sent-routine-hint",
        )

    fun shouldStripVaultKindFromBackup(vaultKind: String): Boolean =
        vaultKind in HISTORY_BACKUP_STRIPPED_VAULT_KINDS

    fun step(state: DeferredThreadState, event: DeferredThreadEvent): DeferredThreadState =
        when (event) {
            DeferredThreadEvent.IncomingControl -> state
            is DeferredThreadEvent.IncomingWhisper -> state
            is DeferredThreadEvent.IncomingImmediateAlert ->
                state.copy(
                    releasedUnreadCount = state.releasedUnreadCount + 1,
                    archived = if (state.muted) state.archived else false,
                    firedNotificationsCount =
                        if (state.muted) state.firedNotificationsCount
                        else state.firedNotificationsCount + 1,
                    lastCollapsedNotificationCount =
                        if (state.muted) state.lastCollapsedNotificationCount else 1,
                )
            is DeferredThreadEvent.IncomingDeferredHold -> {
                if (event.releaseAtMs <= event.nowMs) {
                    step(state, DeferredThreadEvent.IncomingImmediateAlert(event.messageId))
                } else if (state.heldMessages.any { it.messageId == event.messageId }) {
                    state
                } else {
                    state.copy(
                        heldMessages =
                            state.heldMessages +
                                HeldDeferredMessage(event.messageId, event.releaseAtMs)
                    )
                }
            }
            is DeferredThreadEvent.AdvanceClock ->
                advanceClock(
                    state = state,
                    nowMs = event.nowMs,
                    failClosed =
                        !event.isAccountActive ||
                            event.isBlocked ||
                            event.hasUnreviewedIdentityChange,
                )
            DeferredThreadEvent.OpenOrReadThread ->
                state.copy(
                    releasedUnreadCount = 0,
                    manualUnread = false,
                    heldMessages = emptyList(),
                )
            is DeferredThreadEvent.DeleteOrExpireMessage ->
                state.copy(
                    heldMessages = state.heldMessages.filterNot { it.messageId == event.messageId }
                )
            is DeferredThreadEvent.SetMuted -> state.copy(muted = event.muted)
            DeferredThreadEvent.PeerBlockedOrIdentityChanged,
            DeferredThreadEvent.PeerUntrusted -> state.copy(heldMessages = emptyList())
            DeferredThreadEvent.AccountSignedOutOrErased ->
                DeferredThreadState(
                    releasedUnreadCount = 0,
                    manualUnread = false,
                    archived = false,
                    muted = false,
                    heldMessages = emptyList(),
                    firedNotificationsCount = state.firedNotificationsCount,
                    lastCollapsedNotificationCount = state.lastCollapsedNotificationCount,
                )
            DeferredThreadEvent.ManualReleaseNow -> {
                if (state.heldMessages.isEmpty()) {
                    state
                } else {
                    state.copy(
                        releasedUnreadCount = state.releasedUnreadCount + state.heldMessages.size,
                        archived = if (state.muted) state.archived else false,
                        heldMessages = emptyList(),
                    )
                }
            }
        }

    private fun advanceClock(
        state: DeferredThreadState,
        nowMs: Long,
        failClosed: Boolean,
    ): DeferredThreadState {
        if (failClosed) {
            return state.copy(heldMessages = emptyList())
        }
        val (due, remaining) = state.heldMessages.partition { it.releaseAtMs <= nowMs }
        if (due.isEmpty()) return state
        return state.copy(
            releasedUnreadCount = state.releasedUnreadCount + due.size,
            archived = if (state.muted) state.archived else false,
            heldMessages = remaining,
            firedNotificationsCount =
                if (state.muted) state.firedNotificationsCount
                else state.firedNotificationsCount + 1,
            lastCollapsedNotificationCount =
                if (state.muted) state.lastCollapsedNotificationCount else due.size,
        )
    }
}
