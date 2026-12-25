package co.fallsoft.vipi.chat

import co.fallsoft.vipi.crypto.VaultStore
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
import co.fallsoft.vipi.etiquette.HeldDeferredMessage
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
) {
    val conversationKey: String
        get() = EtiquetteHoldStore.conversationKey(conversationId, isGroup)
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
            conversationId = sender,
            isGroup = false,
            messageId = messageId,
            senderId = sender,
            createdAtMs = createdAtMs,
            nowMs = nowMs,
            muted = listPrefs.muted,
            decision = decision,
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
        val rosterMuted =
            vault.get("group-roster", groupId.toString())?.let {
                runCatching {
                        GroupSnapshot.parse(GroupsStore.json(it)).pushLevel == GroupPushLevel.MUTED
                    }
                    .getOrDefault(false)
            } == true
        val effectiveMuted = prefs.muted || rosterMuted
        val isBlocked = vault.get("blocked", sender.toString()) != null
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
                )
            )
        return applyDecisionInTransaction(
            vault = vault,
            conversationId = groupId,
            isGroup = true,
            messageId = messageId,
            senderId = sender,
            createdAtMs = createdAtMs,
            nowMs = nowMs,
            muted = effectiveMuted,
            decision = decision,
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

    private fun applyDecisionInTransaction(
        vault: VaultStore,
        conversationId: UUID,
        isGroup: Boolean,
        messageId: UUID,
        senderId: UUID,
        createdAtMs: Long,
        nowMs: Long,
        muted: Boolean,
        decision: EtiquettePolicyDecision,
    ): IncomingEtiquetteHoldOutcome {
        val releaseAtMs = decision.deliverAlertAtMs
        if (
            decision.action == EtiquetteDecisionAction.DEFER &&
                releaseAtMs != null &&
                releaseAtMs > nowMs
        ) {
            persistHeldRecordInTransaction(
                vault = vault,
                record =
                    HeldMessageRecord(
                        messageId = messageId,
                        conversationId = conversationId,
                        isGroup = isGroup,
                        releaseAtMs = releaseAtMs,
                        released = false,
                        createdAtMs = createdAtMs,
                        senderId = senderId,
                    ),
                muted = muted,
                nowMs = nowMs,
            )
            return IncomingEtiquetteHoldOutcome(
                isHeld = true,
                isSilent = false,
                releaseAtMs = releaseAtMs,
                decision = decision,
            )
        }
        val silent =
            decision.action in
                setOf(
                    EtiquetteDecisionAction.SILENT,
                    EtiquetteDecisionAction.SUPPRESS,
                    EtiquetteDecisionAction.DROP,
                )
        return IncomingEtiquetteHoldOutcome(
            isHeld = false,
            isSilent = silent,
            releaseAtMs = null,
            decision = decision,
        )
    }

    fun persistHeldRecordInTransaction(
        vault: VaultStore,
        record: HeldMessageRecord,
        muted: Boolean,
        nowMs: Long,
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
        vault.put(KIND_HELD_ALERT, record.storageId, encodeRecord(record))
        return refreshMetaInTransaction(vault, record.conversationId, record.isGroup, muted)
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
        vault.remove(KIND_HELD_ALERT, recordKey(conversationId, isGroup, messageId))
        return refreshMetaInTransaction(vault, conversationId, isGroup, muted)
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

    private fun refreshMetaInTransaction(
        vault: VaultStore,
        conversationId: UUID,
        isGroup: Boolean,
        muted: Boolean,
    ): HeldConversationMeta? {
        val convKey = conversationKey(conversationId, isGroup)
        val remaining = heldRecordsForConversationInTransaction(vault, conversationId, isGroup)
        val minRelease = remaining.minOfOrNull { it.releaseAtMs }
        if (remaining.isEmpty() || minRelease == null) {
            vault.remove(KIND_HELD_META, convKey)
            return null
        }
        val meta =
            HeldConversationMeta(
                conversationId = conversationId,
                isGroup = isGroup,
                nextReleaseAtMs = minRelease,
                heldCount = remaining.size,
                muted = muted,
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
            .toString()
            .toByteArray(Charsets.UTF_8)

    private fun decodeMeta(bytes: ByteArray): HeldConversationMeta? = runCatching {
        val obj = JSONObject(bytes.toString(Charsets.UTF_8))
        HeldConversationMeta(
            conversationId = UUID.fromString(obj.getString("conversation_id")),
            isGroup = obj.optBoolean("is_group", false),
            nextReleaseAtMs = obj.getLong("next_release_at_ms"),
            heldCount = obj.optInt("held_count", 0),
            muted = obj.optBoolean("muted", false),
        )
    }
        .getOrNull()
}
