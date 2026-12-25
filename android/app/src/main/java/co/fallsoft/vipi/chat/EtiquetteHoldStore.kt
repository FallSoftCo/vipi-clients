package co.fallsoft.vipi.chat

import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.etiquette.ContactEtiquetteOverride
import co.fallsoft.vipi.etiquette.DeferredThreadEvent
import co.fallsoft.vipi.etiquette.DeferredThreadState
import co.fallsoft.vipi.etiquette.DeferredThreadStateMachine
import co.fallsoft.vipi.etiquette.EtiquetteAccountState
import co.fallsoft.vipi.etiquette.EtiquetteBucket
import co.fallsoft.vipi.etiquette.EtiquetteDecisionAction
import co.fallsoft.vipi.etiquette.EtiquetteMode
import co.fallsoft.vipi.etiquette.EtiquettePayload
import co.fallsoft.vipi.etiquette.EtiquettePolicy
import co.fallsoft.vipi.etiquette.EtiquettePolicyDecision
import co.fallsoft.vipi.etiquette.EtiquettePolicyInput
import co.fallsoft.vipi.etiquette.EtiquetteSlotResolver
import co.fallsoft.vipi.etiquette.GroupEtiquettePreference
import co.fallsoft.vipi.etiquette.GroupEtiquettePreferenceMode
import co.fallsoft.vipi.etiquette.HeldDeferredMessage
import co.fallsoft.vipi.etiquette.HoldBurstCoalescer
import co.fallsoft.vipi.etiquette.LocalRoutineEngine
import co.fallsoft.vipi.etiquette.LocalRoutineSchedule
import co.fallsoft.vipi.groups.GroupPushLevel
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupsStore
import java.time.ZoneId
import java.util.UUID
import org.json.JSONObject

/*
 * EtiquetteHoldStore — encrypted MessageVault persistence for Held -> Released deferred message
 * alerts (`deferred-alert` & `deferred-alert-meta`), driven by pure-core `EtiquettePolicy` and
 * `DeferredThreadStateMachine`.
 *
 * Invariants:
 * - While HELD: unread count remains hidden and archived chats remain archived until `releaseAtMs`.
 * - 12-message burst collapses into 1 `deferred-alert-meta` row (minimum `releaseAtMs`) and at most
 *   1 collapsed notification per conversation on release.
 * - Early open, block, mute, identity change, deletion, sign-out, or account erasure cancel held
 *   releases atomically.
 * - `.vipihistory` export strips both `deferred-alert` and `deferred-alert-meta` vault kinds.
 */
internal data class HeldMessageRecord(
    val messageId: UUID,
    val conversationId: UUID,
    val isGroup: Boolean,
    val releaseAtMs: Long,
    val released: Boolean = false,
    val createdAtMs: Long = 0L,
    val senderId: UUID? = null,
) {
    val conversationKey: String
        get() = EtiquetteHoldStore.conversationKey(conversationId, isGroup)

    val storageId: String
        get() = "$conversationKey/$messageId"
}

internal data class HeldConversationMeta(
    val conversationId: UUID,
    val isGroup: Boolean,
    val nextReleaseAtMs: Long,
    val heldCount: Int,
    val muted: Boolean,
    val burstStartedAtMs: Long? = null,
    val burstCapAtMs: Long? = null,
) {
    val conversationKey: String
        get() = EtiquetteHoldStore.conversationKey(conversationId, isGroup)

    fun isOpenBurstWindow(nowMs: Long): Boolean =
        burstStartedAtMs != null &&
            burstCapAtMs != null &&
            nextReleaseAtMs > nowMs &&
            burstCapAtMs > nowMs
}

internal data class IncomingEtiquetteHoldOutcome(
    val isHeld: Boolean,
    val isSilent: Boolean,
    val releaseAtMs: Long?,
    val decision: EtiquettePolicyDecision,
)

internal data class ReleasedConversationAlert(
    val conversationId: UUID,
    val isGroup: Boolean,
    val releasedCount: Int,
    val newestMessageId: UUID,
    val shouldNotify: Boolean,
) {
    val conversationKey: String
        get() = EtiquetteHoldStore.conversationKey(conversationId, isGroup)
}

internal data class DueReleaseBatchResult(
    val alerts: List<ReleasedConversationAlert>,
    val rearmConversations: List<HeldConversationMeta>,
    val clearedConversationKeys: Set<String>,
)

internal object EtiquetteHoldStore {
    const val KIND_HELD_ALERT = "deferred-alert"
    const val KIND_HELD_META = "deferred-alert-meta"

    fun conversationKey(conversationId: UUID, isGroup: Boolean): String =
        if (isGroup) "group:$conversationId" else "direct:$conversationId"

    fun recordKey(conversationId: UUID, isGroup: Boolean, messageId: UUID): String =
        "${conversationKey(conversationId, isGroup)}/$messageId"

    fun evaluateIncomingDirectInTransaction(
        vault: VaultStore,
        sender: UUID,
        messageId: UUID,
        createdAtMs: Long,
        nowMs: Long,
        etiquette: EtiquettePayload?,
        transportSilent: Boolean = false,
        isNonTimelineControl: Boolean = false,
        currentZoneId: String = ZoneId.systemDefault().id,
    ): IncomingEtiquetteHoldOutcome {
        val config = LocalRoutineStore.readConfigInTransaction(vault, currentZoneId)
        val policy = LocalRoutineStore.contactPolicyInTransaction(vault, sender)
        val trust = LocalRoutineStore.trustContextInTransaction(vault, sender)
        val listPrefs = ChatListPrefsStore.getDirectInTransaction(vault, sender)
        val existingMeta =
            conversationMetaInTransaction(vault, sender, isGroup = false)?.takeIf {
                it.isOpenBurstWindow(nowMs)
            }
        val effectiveMode = etiquette?.mode ?: EtiquettePayload.fallbackMode(transportSilent)
        val senderDeliverAt =
            resolveIncomingTargetDeliverAtMs(
                etiquette = etiquette,
                createdAtMs = createdAtMs,
                localTz = config.schedule.tz,
            )
        val decision =
            EtiquettePolicy.resolve(
                EtiquettePolicyInput(
                    nowMs = nowMs,
                    createdAtMs = createdAtMs,
                    accountState = EtiquetteAccountState.ACTIVE,
                    isBlocked = trust.isBlocked,
                    hasUnreviewedIdentityChange = trust.hasUnreviewedIdentityChange,
                    isNonTimelineControl = isNonTimelineControl,
                    isChatMuted = listPrefs.muted,
                    isTrusted = trust.isTrusted,
                    isGuestPeer = trust.isGuest,
                    contactOverride = policy.override,
                    vipUrgentOnly = policy.vipUrgentOnly,
                    globalUrgentKnockEnabled = config.globalUrgentKnockEnabled,
                    lastUrgentKnockAtMs = policy.lastUrgentKnockAtMs,
                    receiverSchedule = config.schedule,
                    senderMode = effectiveMode,
                    senderDeliverAtMs = senderDeliverAt,
                    senderBurstHoldSec = etiquette?.burstHoldSec,
                    existingBurstStartedAtMs = existingMeta?.burstStartedAtMs,
                    existingBurstFireAtMs = existingMeta?.nextReleaseAtMs,
                    existingBurstCapAtMs = existingMeta?.burstCapAtMs,
                    receiverEtiquetteMode = config.deviceEtiquette.mode,
                    receiverBurstHoldSec = config.deviceEtiquette.effectiveBurstHoldSeconds,
                )
            )
        decision.recordUrgentKnockAtMs?.let { knockedAt ->
            LocalRoutineStore.saveContactPolicyInTransaction(
                vault,
                sender,
                policy.copy(lastUrgentKnockAtMs = knockedAt),
            )
        }
        return applyDecisionInTransaction(
            vault = vault,
            req =
                DecisionApplyRequest(
                    conversationId = sender,
                    isGroup = false,
                    messageId = messageId,
                    senderId = sender,
                    createdAtMs = createdAtMs,
                    nowMs = nowMs,
                    muted = listPrefs.muted,
                    effectiveMode = effectiveMode,
                    senderDeliverAtMs = senderDeliverAt,
                    receiverSchedule = config.schedule,
                    contactOverride = policy.override,
                    decision = decision,
                ),
        )
    }

    fun evaluateIncomingGroupInTransaction(
        vault: VaultStore,
        groupId: UUID,
        sender: UUID,
        messageId: UUID,
        createdAtMs: Long,
        nowMs: Long,
        etiquette: EtiquettePayload?,
        transportSilent: Boolean = false,
        isNonTimelineControl: Boolean = false,
        currentZoneId: String = ZoneId.systemDefault().id,
    ): IncomingEtiquetteHoldOutcome {
        val config = LocalRoutineStore.readConfigInTransaction(vault, currentZoneId)
        val groupStore = GroupsStore(vault)
        val prefs = groupStore.preferencesInTransaction(groupId)
        val rosterSnapshot =
            vault.get("group-roster", groupId.toString())?.let {
                runCatching { GroupSnapshot.parse(GroupsStore.json(it)) }.getOrNull()
            }
        val rosterMuted = rosterSnapshot?.pushLevel == GroupPushLevel.MUTED
        val effectiveMuted = prefs.muted || rosterMuted
        val isBlocked = vault.get("blocked", sender.toString()) != null
        val effectiveReceiverPref =
            mergeReceiverEtiquettePreference(
                groupPreference =
                    rosterSnapshot?.etiquettePreference ?: GroupEtiquettePreference.DEFAULT,
                devicePreference = config.deviceEtiquette,
            )
        val existingMeta =
            conversationMetaInTransaction(vault, groupId, isGroup = true)?.takeIf {
                it.isOpenBurstWindow(nowMs)
            }
        val effectiveMode = etiquette?.mode ?: EtiquettePayload.fallbackMode(transportSilent)
        // Named buckets in Groups v2 always resolve locally in each receiver's own IANA timezone.
        val senderDeliverAt =
            resolveIncomingTargetDeliverAtMs(
                etiquette = etiquette,
                createdAtMs = createdAtMs,
                localTz = config.schedule.tz,
                preferLocalNamedBucket = true,
            )
        val decision =
            EtiquettePolicy.resolve(
                EtiquettePolicyInput(
                    nowMs = nowMs,
                    createdAtMs = createdAtMs,
                    accountState = EtiquetteAccountState.ACTIVE,
                    isBlocked = isBlocked,
                    hasUnreviewedIdentityChange = false,
                    isNonTimelineControl = isNonTimelineControl,
                    isChatMuted = effectiveMuted,
                    isTrusted = true,
                    isGuestPeer = false,
                    receiverSchedule = config.schedule,
                    senderMode = effectiveMode,
                    senderDeliverAtMs = senderDeliverAt,
                    senderBurstHoldSec = etiquette?.burstHoldSec,
                    existingBurstStartedAtMs = existingMeta?.burstStartedAtMs,
                    existingBurstFireAtMs = existingMeta?.nextReleaseAtMs,
                    existingBurstCapAtMs = existingMeta?.burstCapAtMs,
                    receiverEtiquetteMode = effectiveReceiverPref.mode,
                    receiverBurstHoldSec = effectiveReceiverPref.effectiveBurstHoldSeconds,
                )
            )
        return applyDecisionInTransaction(
            vault = vault,
            req =
                DecisionApplyRequest(
                    conversationId = groupId,
                    isGroup = true,
                    messageId = messageId,
                    senderId = sender,
                    createdAtMs = createdAtMs,
                    nowMs = nowMs,
                    muted = effectiveMuted,
                    effectiveMode = effectiveMode,
                    senderDeliverAtMs = senderDeliverAt,
                    receiverSchedule = config.schedule,
                    contactOverride = ContactEtiquetteOverride.DEFAULT,
                    decision = decision,
                ),
        )
    }

    private fun resolveIncomingTargetDeliverAtMs(
        etiquette: EtiquettePayload?,
        createdAtMs: Long,
        localTz: String,
        preferLocalNamedBucket: Boolean = false,
    ): Long? {
        if (etiquette == null || etiquette.mode != EtiquetteMode.DEFER) return null
        val bucket = etiquette.bucket
        if (
            bucket != null &&
                bucket != EtiquetteBucket.CUSTOM &&
                (preferLocalNamedBucket || etiquette.deliverAlertAtMs == null)
        ) {
            return EtiquetteSlotResolver.resolveBucket(
                    bucket = bucket,
                    nowMs = createdAtMs,
                    senderTz = localTz,
                    peerRoutineHint = null,
                    peerTimezoneId = localTz,
                )
                .deliverAlertAtMs
        }
        return etiquette.deliverAlertAtMs
    }

    private data class DecisionApplyRequest(
        val conversationId: UUID,
        val isGroup: Boolean,
        val messageId: UUID,
        val senderId: UUID,
        val createdAtMs: Long,
        val nowMs: Long,
        val muted: Boolean,
        val effectiveMode: EtiquetteMode,
        val senderDeliverAtMs: Long?,
        val receiverSchedule: LocalRoutineSchedule,
        val contactOverride: ContactEtiquetteOverride,
        val decision: EtiquettePolicyDecision,
    )

    private fun resolveMutedDeferredReleaseAtMs(req: DecisionApplyRequest): Long? {
        if (req.decision.deliverAlertAtMs != null) return req.decision.deliverAlertAtMs
        if (
            !req.muted ||
                req.decision.action != EtiquetteDecisionAction.SUPPRESS ||
                req.effectiveMode != EtiquetteMode.DEFER ||
                req.senderDeliverAtMs == null
        ) {
            return null
        }
        val clamped =
            req.senderDeliverAtMs.coerceIn(
                req.createdAtMs,
                req.createdAtMs + EtiquettePayload.MAX_DEFER_HORIZON_MS,
            )
        if (clamped <= req.nowMs) return null
        return if (req.contactOverride == ContactEtiquetteOverride.VIP) {
            clamped
        } else {
            maxOf(clamped, LocalRoutineEngine.nextOpenAtOrAfter(req.receiverSchedule, clamped))
        }
    }

    private fun applyDecisionInTransaction(
        vault: VaultStore,
        req: DecisionApplyRequest,
    ): IncomingEtiquetteHoldOutcome {
        val releaseAtMs = resolveMutedDeferredReleaseAtMs(req)
        val shouldHold =
            releaseAtMs != null &&
                releaseAtMs > req.nowMs &&
                req.decision.action in
                    setOf(
                        EtiquetteDecisionAction.DEFER,
                        EtiquetteDecisionAction.GATE,
                        EtiquetteDecisionAction.SUPPRESS,
                    )
        if (shouldHold) {
            val resolvedReleaseAtMs = requireNotNull(releaseAtMs)
            val isBurstHold = req.decision.reason in BURST_HOLD_REASONS
            val existingOpenBurst =
                if (isBurstHold) {
                    conversationMetaInTransaction(vault, req.conversationId, req.isGroup)?.takeIf {
                        it.isOpenBurstWindow(req.nowMs)
                    }
                } else {
                    null
                }
            val burstStartedAtMs =
                if (isBurstHold) existingOpenBurst?.burstStartedAtMs ?: req.nowMs else null
            val burstCapAtMs =
                if (isBurstHold) {
                    existingOpenBurst?.burstCapAtMs
                        ?: (req.nowMs + HoldBurstCoalescer.MAX_BURST_CAP_MS)
                } else {
                    null
                }
            persistHeldRecordInTransaction(
                vault = vault,
                record =
                    HeldMessageRecord(
                        messageId = req.messageId,
                        conversationId = req.conversationId,
                        isGroup = req.isGroup,
                        releaseAtMs = resolvedReleaseAtMs,
                        released = false,
                        createdAtMs = req.createdAtMs,
                        senderId = req.senderId,
                    ),
                muted = req.muted,
                nowMs = req.nowMs,
                burstStartedAtMs = burstStartedAtMs,
                burstCapAtMs = burstCapAtMs,
            )
            return IncomingEtiquetteHoldOutcome(
                isHeld = true,
                isSilent = false,
                releaseAtMs = resolvedReleaseAtMs,
                decision = req.decision,
            )
        }
        val silent =
            req.decision.action in
                setOf(
                    EtiquetteDecisionAction.SILENT,
                    EtiquetteDecisionAction.SUPPRESS,
                    EtiquetteDecisionAction.DROP,
                ) ||
                (req.decision.action == EtiquetteDecisionAction.GATE &&
                    req.effectiveMode == EtiquetteMode.SILENT)
        return IncomingEtiquetteHoldOutcome(
            isHeld = false,
            isSilent = silent,
            releaseAtMs = null,
            decision = req.decision,
        )
    }

    fun persistHeldRecordInTransaction(
        vault: VaultStore,
        record: HeldMessageRecord,
        muted: Boolean,
        nowMs: Long,
        burstStartedAtMs: Long? = null,
        burstCapAtMs: Long? = null,
    ): HeldConversationMeta? {
        val existing =
            heldRecordsForConversationInTransaction(vault, record.conversationId, record.isGroup)
        val initialState =
            DeferredThreadState(
                muted = muted,
                heldMessages =
                    existing.map { HeldDeferredMessage(it.messageId.toString(), it.releaseAtMs) },
            )
        val stepped =
            DeferredThreadStateMachine.step(
                initialState,
                DeferredThreadEvent.IncomingDeferredHold(
                    messageId = record.messageId.toString(),
                    releaseAtMs = record.releaseAtMs,
                    nowMs = nowMs,
                ),
            )
        if (stepped.heldMessages.none { it.messageId == record.messageId.toString() }) {
            return refreshMetaInTransaction(vault, record.conversationId, record.isGroup, muted)
        }
        if (burstStartedAtMs != null && burstCapAtMs != null) {
            for (prior in existing) {
                if (prior.releaseAtMs <= burstCapAtMs && prior.releaseAtMs < record.releaseAtMs) {
                    val slid = prior.copy(releaseAtMs = record.releaseAtMs)
                    vault.put(KIND_HELD_ALERT, slid.storageId, encodeRecord(slid))
                }
            }
        }
        vault.put(KIND_HELD_ALERT, record.storageId, encodeRecord(record))
        return refreshMetaInTransaction(
            vault = vault,
            conversationId = record.conversationId,
            isGroup = record.isGroup,
            muted = muted,
            burstStartedAtMs = burstStartedAtMs,
            burstCapAtMs = burstCapAtMs,
        )
    }

    fun isMessageHeldInTransaction(
        vault: VaultStore,
        conversationId: UUID,
        isGroup: Boolean,
        messageId: UUID,
    ): Boolean {
        val bytes =
            vault.get(KIND_HELD_ALERT, recordKey(conversationId, isGroup, messageId))
                ?: return false
        return decodeRecord(bytes)?.released == false
    }

    fun heldMessageIdsInTransaction(
        vault: VaultStore,
        conversationId: UUID,
        isGroup: Boolean,
    ): Set<UUID> =
        heldRecordsForConversationInTransaction(vault, conversationId, isGroup).mapTo(HashSet()) {
            it.messageId
        }

    fun heldRecordsForConversation(
        vault: VaultStore,
        conversationId: UUID,
        isGroup: Boolean,
    ): List<HeldMessageRecord> = vault.transaction {
        heldRecordsForConversationInTransaction(vault, conversationId, isGroup)
    }

    fun heldRecordsForConversationInTransaction(
        vault: VaultStore,
        conversationId: UUID,
        isGroup: Boolean,
    ): List<HeldMessageRecord> {
        val prefix = "${conversationKey(conversationId, isGroup)}/"
        return vault
            .ids(KIND_HELD_ALERT)
            .asSequence()
            .filter { it.startsWith(prefix) }
            .mapNotNull { id -> vault.get(KIND_HELD_ALERT, id)?.let(::decodeRecord) }
            .filter { !it.released }
            .sortedBy { it.releaseAtMs }
            .toList()
    }

    fun allPendingConversationMetas(vault: VaultStore): List<HeldConversationMeta> =
        vault.transaction {
            allPendingConversationMetasInTransaction(vault)
        }

    fun allPendingConversationMetasInTransaction(vault: VaultStore): List<HeldConversationMeta> =
        vault.ids(KIND_HELD_META).mapNotNull { key ->
            vault.get(KIND_HELD_META, key)?.let(::decodeMeta)?.takeIf { it.heldCount > 0 }
        }

    fun conversationMetaInTransaction(
        vault: VaultStore,
        conversationId: UUID,
        isGroup: Boolean,
    ): HeldConversationMeta? =
        vault
            .get(KIND_HELD_META, conversationKey(conversationId, isGroup))
            ?.let(::decodeMeta)
            ?.takeIf { it.heldCount > 0 }

    fun cancelConversation(vault: VaultStore, conversationId: UUID, isGroup: Boolean): Int =
        vault.transaction {
            cancelConversationInTransaction(vault, conversationId, isGroup)
        }

    fun cancelConversationInTransaction(
        vault: VaultStore,
        conversationId: UUID,
        isGroup: Boolean,
    ): Int {
        val convKey = conversationKey(conversationId, isGroup)
        val prefix = "$convKey/"
        var removed = 0
        for (id in vault.ids(KIND_HELD_ALERT)) {
            if (id.startsWith(prefix)) {
                vault.remove(KIND_HELD_ALERT, id)
                removed++
            }
        }
        vault.remove(KIND_HELD_META, convKey)
        return removed
    }

    fun cancelDirectBatchInTransaction(vault: VaultStore, peers: Set<UUID>): Int {
        if (peers.isEmpty()) return 0
        val prefixes =
            peers.mapTo(HashSet(peers.size)) { "${conversationKey(it, isGroup = false)}/" }
        var removed = 0
        for (id in vault.ids(KIND_HELD_ALERT)) {
            val slash = id.indexOf('/')
            if (slash > 0 && id.substring(0, slash + 1) in prefixes) {
                vault.remove(KIND_HELD_ALERT, id)
                removed++
            }
        }
        for (peer in peers) {
            vault.remove(KIND_HELD_META, conversationKey(peer, isGroup = false))
        }
        return removed
    }

    fun onMessageDeletedOrExpiredInTransaction(
        vault: VaultStore,
        conversationId: UUID,
        isGroup: Boolean,
        messageId: UUID,
        muted: Boolean,
    ): HeldConversationMeta? {
        val existing = heldRecordsForConversationInTransaction(vault, conversationId, isGroup)
        val stepped =
            DeferredThreadStateMachine.step(
                DeferredThreadState(
                    muted = muted,
                    heldMessages =
                        existing.map {
                            HeldDeferredMessage(it.messageId.toString(), it.releaseAtMs)
                        },
                ),
                DeferredThreadEvent.DeleteOrExpireMessage(messageId.toString()),
            )
        if (stepped.heldMessages.none { it.messageId == messageId.toString() }) {
            vault.remove(KIND_HELD_ALERT, recordKey(conversationId, isGroup, messageId))
        }
        return refreshMetaInTransaction(vault, conversationId, isGroup, muted)
    }

    fun sweepDeletedOrExpiredInTransaction(vault: VaultStore, nowMs: Long): Int {
        var swept = 0
        for (id in vault.ids(KIND_HELD_ALERT)) {
            val rec = vault.get(KIND_HELD_ALERT, id)?.let(::decodeRecord) ?: continue
            val ttlExpired =
                rec.createdAtMs > 0L && nowMs >= Math.addExact(rec.createdAtMs, MessageJournal.TTL)
            val missingUnderlying =
                if (rec.isGroup) {
                    vault.get("group-message", "${rec.conversationId}/${rec.messageId}") == null
                } else {
                    vault.get("incoming", rec.messageId.toString()) == null
                }
            if (ttlExpired || missingUnderlying) {
                val muted =
                    if (rec.isGroup) {
                        val gs = GroupsStore(vault)
                        val prefs = gs.preferencesInTransaction(rec.conversationId)
                        val rosterMuted =
                            vault.get("group-roster", rec.conversationId.toString())?.let {
                                runCatching {
                                        GroupSnapshot.parse(GroupsStore.json(it)).pushLevel ==
                                            GroupPushLevel.MUTED
                                    }
                                    .getOrDefault(false)
                            } == true
                        prefs.muted || rosterMuted
                    } else {
                        ChatListPrefsStore.getDirectInTransaction(vault, rec.conversationId).muted
                    }
                onMessageDeletedOrExpiredInTransaction(
                    vault = vault,
                    conversationId = rec.conversationId,
                    isGroup = rec.isGroup,
                    messageId = rec.messageId,
                    muted = muted,
                )
                swept++
            }
        }
        return swept
    }

    fun setConversationMutedInTransaction(
        vault: VaultStore,
        conversationId: UUID,
        isGroup: Boolean,
        muted: Boolean,
    ): HeldConversationMeta? = refreshMetaInTransaction(vault, conversationId, isGroup, muted)

    fun cancelAllInTransaction(vault: VaultStore): Int {
        var removed = 0
        for (id in vault.ids(KIND_HELD_ALERT)) {
            vault.remove(KIND_HELD_ALERT, id)
            removed++
        }
        for (id in vault.ids(KIND_HELD_META)) {
            vault.remove(KIND_HELD_META, id)
        }
        return removed
    }

    /**
     * Promotes all due (`releaseAtMs <= nowMs`) held messages from `HELD -> RELEASED`, updating
     * direct/group unread counts & archive state atomically, and returning at most **1 collapsed
     * alert per conversation** even across a 12-message burst.
     */
    fun releaseDue(
        vault: VaultStore,
        nowMs: Long = System.currentTimeMillis(),
        isAccountActive: Boolean = true,
    ): DueReleaseBatchResult = vault.transaction {
        releaseDueInTransaction(vault, nowMs, isAccountActive)
    }

    fun releaseDueInTransaction(
        vault: VaultStore,
        nowMs: Long = System.currentTimeMillis(),
        isAccountActive: Boolean = true,
    ): DueReleaseBatchResult {
        val preReleaseMetaKeys = vault.ids(KIND_HELD_META).toSet()
        sweepDeletedOrExpiredInTransaction(vault, nowMs)
        val grouped = LinkedHashMap<String, MutableList<HeldMessageRecord>>()
        for (id in vault.ids(KIND_HELD_ALERT)) {
            val rec = vault.get(KIND_HELD_ALERT, id)?.let(::decodeRecord) ?: continue
            if (rec.released) {
                vault.remove(KIND_HELD_ALERT, id)
                continue
            }
            grouped.getOrPut(rec.conversationKey) { mutableListOf() }.add(rec)
        }
        val alerts = mutableListOf<ReleasedConversationAlert>()
        val rearm = mutableListOf<HeldConversationMeta>()
        val cleared = LinkedHashSet<String>()

        for ((convKey, records) in grouped) {
            val sample = records.first()
            if (sample.isGroup) {
                processGroupConversationDueInTransaction(
                    vault = vault,
                    groupId = sample.conversationId,
                    records = records,
                    nowMs = nowMs,
                    isAccountActive = isAccountActive,
                    alerts = alerts,
                    rearm = rearm,
                    cleared = cleared,
                )
            } else {
                processDirectConversationDueInTransaction(
                    vault = vault,
                    peer = sample.conversationId,
                    records = records,
                    nowMs = nowMs,
                    isAccountActive = isAccountActive,
                    alerts = alerts,
                    rearm = rearm,
                    cleared = cleared,
                )
            }
            if (convKey !in cleared && rearm.none { it.conversationKey == convKey }) {
                if (vault.get(KIND_HELD_META, convKey) == null) cleared += convKey
            }
        }
        for (priorKey in preReleaseMetaKeys) {
            if (priorKey !in cleared && vault.get(KIND_HELD_META, priorKey) == null) {
                cleared += priorKey
            }
        }
        return DueReleaseBatchResult(
            alerts = alerts,
            rearmConversations = rearm,
            clearedConversationKeys = cleared,
        )
    }

    private fun processDirectConversationDueInTransaction(
        vault: VaultStore,
        peer: UUID,
        records: List<HeldMessageRecord>,
        nowMs: Long,
        isAccountActive: Boolean,
        alerts: MutableList<ReleasedConversationAlert>,
        rearm: MutableList<HeldConversationMeta>,
        cleared: MutableSet<String>,
    ) {
        val convKey = conversationKey(peer, isGroup = false)
        val isBlocked = vault.get("blocked", peer.toString()) != null
        val recoveryNeeded = vault.get("peer-recovery-needed", peer.toString()) != null
        val listPrefs = ChatListPrefsStore.getDirectInTransaction(vault, peer)
        val rawThread = vault.get("thread", peer.toString())
        val threadSummary = rawThread?.let {
            runCatching { JSONObject(it.toString(Charsets.UTF_8)) }.getOrNull()
        }
        val currentUnread = threadSummary?.optInt("unread", 0) ?: 0
        val before =
            DeferredThreadState(
                releasedUnreadCount = currentUnread,
                manualUnread = listPrefs.manualUnread,
                archived = listPrefs.archived,
                muted = listPrefs.muted,
                heldMessages =
                    records.map { HeldDeferredMessage(it.messageId.toString(), it.releaseAtMs) },
            )
        val after =
            DeferredThreadStateMachine.step(
                before,
                DeferredThreadEvent.AdvanceClock(
                    nowMs = nowMs,
                    isBlocked = isBlocked,
                    hasUnreviewedIdentityChange = recoveryNeeded,
                    isAccountActive = isAccountActive,
                ),
            )
        if (!isAccountActive || isBlocked || recoveryNeeded) {
            cancelConversationInTransaction(vault, peer, isGroup = false)
            cleared += convKey
            return
        }
        val remainingIds = after.heldMessages.mapTo(HashSet()) { it.messageId }
        val dueRecords = records.filter { it.messageId.toString() !in remainingIds }
        if (dueRecords.isEmpty()) {
            refreshMetaInTransaction(vault, peer, isGroup = false, muted = listPrefs.muted)?.let {
                if (!it.muted) rearm += it
            }
            return
        }
        for (rec in dueRecords) {
            vault.remove(KIND_HELD_ALERT, rec.storageId)
        }
        val newestDue =
            dueRecords.maxWithOrNull(
                compareBy<HeldMessageRecord>({ it.createdAtMs }, { it.releaseAtMs })
            )!!
        if (threadSummary != null) {
            threadSummary.put("unread", after.visibleUnreadCount)
            val consent = vault.get("local", "notification-previews")?.toString(Charsets.UTF_8)
            threadSummary
                .put("notificationMessage", newestDue.messageId.toString())
                .put("notificationConsent", consent)
                .put("notificationDeliveryTracked", true)
            vault.put(
                "thread",
                peer.toString(),
                threadSummary.toString().toByteArray(Charsets.UTF_8),
            )
        }
        if (after.archived != listPrefs.archived) {
            ChatListPrefsStore.putDirectInTransaction(
                vault,
                peer,
                listPrefs.copy(archived = after.archived),
            )
        }
        val nextMeta =
            refreshMetaInTransaction(vault, peer, isGroup = false, muted = listPrefs.muted)
        if (nextMeta != null && !nextMeta.muted) {
            rearm += nextMeta
        } else {
            cleared += convKey
        }
        alerts +=
            ReleasedConversationAlert(
                conversationId = peer,
                isGroup = false,
                releasedCount = dueRecords.size,
                newestMessageId = newestDue.messageId,
                shouldNotify = after.firedNotificationsCount > before.firedNotificationsCount,
            )
    }

    private fun processGroupConversationDueInTransaction(
        vault: VaultStore,
        groupId: UUID,
        records: List<HeldMessageRecord>,
        nowMs: Long,
        isAccountActive: Boolean,
        alerts: MutableList<ReleasedConversationAlert>,
        rearm: MutableList<HeldConversationMeta>,
        cleared: MutableSet<String>,
    ) {
        val convKey = conversationKey(groupId, isGroup = true)
        val groupStore = GroupsStore(vault)
        val activeIds =
            vault.get("group-active", "ids")?.let { bytes ->
                runCatching {
                    val arr = org.json.JSONArray(bytes.toString(Charsets.UTF_8))
                    (0 until arr.length()).map { UUID.fromString(arr.getString(it)) }.toSet()
                }
                    .getOrNull()
            }
        val departed = activeIds != null && groupId !in activeIds
        val prefs = groupStore.preferencesInTransaction(groupId)
        val rosterMuted =
            vault.get("group-roster", groupId.toString())?.let {
                runCatching {
                        GroupSnapshot.parse(GroupsStore.json(it)).pushLevel == GroupPushLevel.MUTED
                    }
                    .getOrDefault(false)
            } == true
        val effectiveMuted = prefs.muted || rosterMuted
        val before =
            DeferredThreadState(
                releasedUnreadCount = 0,
                manualUnread = prefs.manualUnread,
                archived = prefs.archived,
                muted = effectiveMuted,
                heldMessages =
                    records.map { HeldDeferredMessage(it.messageId.toString(), it.releaseAtMs) },
            )
        val after =
            DeferredThreadStateMachine.step(
                before,
                DeferredThreadEvent.AdvanceClock(
                    nowMs = nowMs,
                    isBlocked = departed,
                    hasUnreviewedIdentityChange = false,
                    isAccountActive = isAccountActive,
                ),
            )
        if (!isAccountActive || departed) {
            cancelConversationInTransaction(vault, groupId, isGroup = true)
            cleared += convKey
            return
        }
        val remainingIds = after.heldMessages.mapTo(HashSet()) { it.messageId }
        val dueRecords = records.filter { it.messageId.toString() !in remainingIds }
        if (dueRecords.isEmpty()) {
            refreshMetaInTransaction(vault, groupId, isGroup = true, muted = effectiveMuted)?.let {
                if (!it.muted) rearm += it
            }
            return
        }
        for (rec in dueRecords) {
            vault.remove(KIND_HELD_ALERT, rec.storageId)
        }
        // Invalidate cached group-inbox summary so unread count recalculates cleanly with released
        // messages.
        vault.remove("group-inbox", groupId.toString())
        if (after.archived != prefs.archived) {
            groupStore.preferencesInTransactionWrite(groupId, prefs.copy(archived = after.archived))
        }
        val newestDue =
            dueRecords.maxWithOrNull(
                compareBy<HeldMessageRecord>({ it.createdAtMs }, { it.releaseAtMs })
            )!!
        val nextMeta =
            refreshMetaInTransaction(vault, groupId, isGroup = true, muted = effectiveMuted)
        if (nextMeta != null && !nextMeta.muted) {
            rearm += nextMeta
        } else {
            cleared += convKey
        }
        alerts +=
            ReleasedConversationAlert(
                conversationId = groupId,
                isGroup = true,
                releasedCount = dueRecords.size,
                newestMessageId = newestDue.messageId,
                shouldNotify = after.firedNotificationsCount > before.firedNotificationsCount,
            )
    }

    private val BURST_HOLD_REASONS =
        setOf("sender_hold_burst", "receiver_hold_burst", "vip_sender_hold_burst")

    private fun mergeReceiverEtiquettePreference(
        groupPreference: GroupEtiquettePreference,
        devicePreference: GroupEtiquettePreference,
    ): GroupEtiquettePreference {
        if (
            groupPreference.mode == GroupEtiquettePreferenceMode.SILENT ||
                devicePreference.mode == GroupEtiquettePreferenceMode.SILENT
        ) {
            return GroupEtiquettePreference(mode = GroupEtiquettePreferenceMode.SILENT)
        }
        if (
            groupPreference.mode == GroupEtiquettePreferenceMode.HOLD_BURST ||
                devicePreference.mode == GroupEtiquettePreferenceMode.HOLD_BURST
        ) {
            val gHold = groupPreference.effectiveBurstHoldSeconds ?: 0
            val dHold = devicePreference.effectiveBurstHoldSeconds ?: 0
            val hold = HoldBurstCoalescer.clampHoldSeconds(maxOf(gHold, dHold).takeIf { it > 0 })
            return GroupEtiquettePreference(
                mode = GroupEtiquettePreferenceMode.HOLD_BURST,
                burstHoldSeconds = hold,
            )
        }
        return groupPreference.normalized()
    }

    private fun refreshMetaInTransaction(
        vault: VaultStore,
        conversationId: UUID,
        isGroup: Boolean,
        muted: Boolean,
        burstStartedAtMs: Long? = null,
        burstCapAtMs: Long? = null,
    ): HeldConversationMeta? {
        val convKey = conversationKey(conversationId, isGroup)
        val remaining = heldRecordsForConversationInTransaction(vault, conversationId, isGroup)
        val minRelease = remaining.minOfOrNull { it.releaseAtMs }
        if (remaining.isEmpty() || minRelease == null) {
            vault.remove(KIND_HELD_META, convKey)
            return null
        }
        val existingMeta =
            if (burstStartedAtMs == null && burstCapAtMs == null) {
                vault.get(KIND_HELD_META, convKey)?.let(::decodeMeta)
            } else {
                null
            }
        val resolvedBurstStart = burstStartedAtMs ?: existingMeta?.burstStartedAtMs
        val resolvedBurstCap = burstCapAtMs ?: existingMeta?.burstCapAtMs
        val keepBurst =
            resolvedBurstStart != null && resolvedBurstCap != null && minRelease <= resolvedBurstCap
        val meta =
            HeldConversationMeta(
                conversationId = conversationId,
                isGroup = isGroup,
                nextReleaseAtMs = minRelease,
                heldCount = remaining.size,
                muted = muted,
                burstStartedAtMs = if (keepBurst) resolvedBurstStart else null,
                burstCapAtMs = if (keepBurst) resolvedBurstCap else null,
            )
        vault.put(KIND_HELD_META, convKey, encodeMeta(meta))
        return meta
    }

    private fun encodeRecord(record: HeldMessageRecord): ByteArray =
        JSONObject()
            .put("version", 1)
            .put("message_id", record.messageId.toString())
            .put("conversation_id", record.conversationId.toString())
            .put("is_group", record.isGroup)
            .put("release_at_ms", record.releaseAtMs)
            .put("released", record.released)
            .put("created_at_ms", record.createdAtMs)
            .also { obj -> record.senderId?.let { obj.put("sender_id", it.toString()) } }
            .toString()
            .toByteArray(Charsets.UTF_8)

    private fun decodeRecord(bytes: ByteArray): HeldMessageRecord? = runCatching {
        val obj = JSONObject(bytes.toString(Charsets.UTF_8))
        HeldMessageRecord(
            messageId = UUID.fromString(obj.getString("message_id")),
            conversationId = UUID.fromString(obj.getString("conversation_id")),
            isGroup = obj.optBoolean("is_group", false),
            releaseAtMs = obj.getLong("release_at_ms"),
            released = obj.optBoolean("released", false),
            createdAtMs = obj.optLong("created_at_ms", 0L),
            senderId =
                obj.optString("sender_id", "").takeIf { it.isNotBlank() }?.let(UUID::fromString),
        )
    }
        .getOrNull()

    private fun encodeMeta(meta: HeldConversationMeta): ByteArray =
        JSONObject()
            .put("version", 1)
            .put("conversation_id", meta.conversationId.toString())
            .put("is_group", meta.isGroup)
            .put("next_release_at_ms", meta.nextReleaseAtMs)
            .put("held_count", meta.heldCount)
            .put("muted", meta.muted)
            .also { obj ->
                meta.burstStartedAtMs?.let { obj.put("burst_started_at_ms", it) }
                meta.burstCapAtMs?.let { obj.put("burst_cap_at_ms", it) }
            }
            .toString()
            .toByteArray(Charsets.UTF_8)

    private fun decodeMeta(bytes: ByteArray): HeldConversationMeta? = runCatching {
        val obj = JSONObject(bytes.toString(Charsets.UTF_8))
        val burstStart =
            if (obj.has("burst_started_at_ms") && !obj.isNull("burst_started_at_ms")) {
                obj.optLong("burst_started_at_ms", 0L).takeIf { it > 0L }
            } else null
        val burstCap =
            if (obj.has("burst_cap_at_ms") && !obj.isNull("burst_cap_at_ms")) {
                obj.optLong("burst_cap_at_ms", 0L).takeIf { it > 0L }
            } else null
        HeldConversationMeta(
            conversationId = UUID.fromString(obj.getString("conversation_id")),
            isGroup = obj.optBoolean("is_group", false),
            nextReleaseAtMs = obj.getLong("next_release_at_ms"),
            heldCount = obj.optInt("held_count", 0),
            muted = obj.optBoolean("muted", false),
            burstStartedAtMs = burstStart,
            burstCapAtMs = burstCap,
        )
    }
        .getOrNull()
}
