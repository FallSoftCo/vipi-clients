package co.fallsoft.vipi.groups

import android.util.Log
import co.fallsoft.vipi.chat.PeerTimezoneHint
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.crypto.ChatUsageCounter
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.etiquette.EtiquettePayload
import co.fallsoft.vipi.etiquette.EtiquetteTrustContext
import co.fallsoft.vipi.etiquette.GroupBroadcastEtiquetteWirePlan
import co.fallsoft.vipi.etiquette.GroupBroadcastMemberEtiquetteInput
import co.fallsoft.vipi.etiquette.GroupEtiquettePlanner
import co.fallsoft.vipi.etiquette.GroupEtiquettePreference
import co.fallsoft.vipi.etiquette.PeerRoutineHint
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.transport.ServerClock
import co.fallsoft.vipi.transport.ServiceFailure
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * GroupsV2Coordinator — Universal Groups v2 (250-500 members) broadcast send/sync, non-blocking
 * SKDM fanout with persisted skip/backoff, self-healing skdm-request, epoch-free hash-chained
 * compact controls, delta roster sync, v1->v2 upgrade, push-level sync, and batch join approvals.
 *
 * Threading: Runs all PQXDH key establishments, SessionCipher/GroupCipher crypto, and SQLCipher
 * vault transactions on [workDispatcher] (default `Dispatchers.Default`), never blocking Main.
 */
internal data class SkdmDistributionSummary(
    val rotated: Boolean,
    val deliveredCount: Int,
    val skippedBlockedCount: Int,
    val skippedStaleCount: Int,
    val failedLocalCount: Int,
)

internal class GroupsV2Coordinator(
    private val account: UUID,
    private val api: GroupsAPI,
    private val store: GroupsStore,
    private val membership: GroupsMembership,
    val senderKeys: GroupsV2SenderKeys,
    private val workDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val onPeerRecoveryNeeded: (UUID) -> Unit = {},
    private val monoClockMs: () -> Long = GroupsV2BootstrapRecovery::defaultMonotonicClockMs,
    private val wallClockMs: () -> Long = { ServerClock.shared.effectiveServerNowMs() },
    private val certNowMs: () -> Long = { ServerClock.shared.sealedCertCheckNowMs() },
) {
    constructor(
        account: UUID,
        api: GroupsAPI,
        store: GroupsStore,
        core: MessagingCore,
        membership: GroupsMembership,
        senderKeys: GroupsV2SenderKeys = GroupsV2SenderKeys(store.vault, core.store, core),
        workDispatcher: CoroutineDispatcher = Dispatchers.Default,
        onPeerRecoveryNeeded: (UUID) -> Unit = {},
        monoClockMs: () -> Long = GroupsV2BootstrapRecovery::defaultMonotonicClockMs,
        wallClockMs: () -> Long = { ServerClock.shared.effectiveServerNowMs() },
        certNowMs: () -> Long = { ServerClock.shared.sealedCertCheckNowMs() },
    ) : this(
        account,
        api,
        store,
        membership,
        senderKeys,
        workDispatcher,
        onPeerRecoveryNeeded,
        monoClockMs,
        wallClockMs,
        certNowMs,
    )

    internal fun clockSnapshot(): Pair<Long, Long> {
        val now = wallClockMs()
        return now to maxOf(certNowMs(), now)
    }

    internal val bootstrapRecovery =
        GroupsV2BootstrapRecovery(
            account = account,
            api = api,
            store = store,
            membership = membership,
            senderKeys = senderKeys,
            workDispatcher = workDispatcher,
            monoClockMs = monoClockMs,
            wallClockMs = wallClockMs,
        )

    private val v2Api: GroupsV2Api
        get() = api.v2

    private val skdmDistributor =
        GroupsV2SkdmDistributor(
            v2ApiProvider = { v2Api },
            store = store,
            membership = membership,
            senderKeys = senderKeys,
            workDispatcher = workDispatcher,
            onPeerRecoveryNeeded = onPeerRecoveryNeeded,
            ensureFullRoster = ::ensureFullRoster,
            syncRosterDelta = ::syncRosterDelta,
            buildBootstrapZlib = ::buildBootstrapZlib,
        )

    /**
     * Fetches a delta roster update (`GET /v1/groups/{id}?since_epoch=E`), keeping cached members
     * on `unchanged: true` and rotating local Sender Key immediately if any member departed.
     */
    suspend fun syncRosterDelta(cached: GroupSnapshot): GroupSnapshot {
        val sinceEpoch =
            if (!cached.isCompactSummary && cached.members.isNotEmpty()) cached.epoch else null
        return when (val delta = v2Api.detailDelta(cached.id, sinceEpoch)) {
            is GroupDetailDeltaResult.Unchanged -> {
                val merged =
                    cached.copy(
                        epoch = delta.epoch,
                        protocolVersion = delta.protocolVersion,
                        broadcastSeq = delta.broadcastSeq,
                        lastAckedSeq = delta.lastAckedSeq,
                        pushLevel = delta.pushLevel,
                        memberCount = delta.memberCount,
                        etiquetteMode = delta.etiquetteMode,
                        burstHoldSeconds = delta.burstHoldSeconds,
                    )
                withContext(workDispatcher) { store.save(merged) }
                merged
            }
            is GroupDetailDeltaResult.Full -> {
                withContext(workDispatcher) {
                    detectDepartureAndMarkRotation(cached, delta.snapshot)
                    val resolved = resolveTitle(delta.snapshot, cached.title)
                    store.save(resolved)
                    resolved
                }
            }
        }
    }

    /** Ensures full member roster is cached locally before SKDM or admin operations. */
    suspend fun ensureFullRoster(group: GroupSnapshot): GroupSnapshot =
        if (!group.isCompactSummary && group.members.isNotEmpty()) group
        else syncRosterDelta(group.copy(isCompactSummary = true))

    internal fun detectDepartureAndMarkRotation(previous: GroupSnapshot?, next: GroupSnapshot) =
        GroupsV2BroadcastCodec.detectDepartureAndMarkRotation(
            membership = membership,
            senderKeys = senderKeys,
            previous = previous,
            next = next,
        )

    /**
     * Best-effort, non-blocking SKDM distribution to every active roster member whose current
     * `device_id` has not yet received our active Sender Key.
     */
    suspend fun distributeMissingSkdms(
        group: GroupSnapshot,
        blockedPeers: Set<UUID> = emptySet(),
        onlyTargets: Set<UUID>? = null,
        bootstrapTargets: Set<UUID> = emptySet(),
        forceRotate: Boolean = false,
        forceReason: String? = null,
        nowMs: Long = clockSnapshot().first,
    ): SkdmDistributionSummary =
        skdmDistributor.distributeMissingSkdms(
            group = group,
            request =
                SkdmDistributionRequest(
                    blockedPeers = blockedPeers,
                    onlyTargets = onlyTargets,
                    bootstrapTargets = bootstrapTargets,
                    forceRotate = forceRotate,
                    forceReason = forceReason,
                    nowMs = nowMs,
                ),
        )

    /**
     * Encrypts and posts 1 single Sender Key broadcast ciphertext (`POST
     * /v1/groups/{id}/broadcast`) using `:core`'s canonical [GroupV2BroadcastPayload].
     */
    suspend fun sendBroadcastMessage(
        group: GroupSnapshot,
        message: GroupMessage,
        blockedPeers: Set<UUID> = emptySet(),
        mentionUserIds: List<UUID> = emptyList(),
        uploadAttachment: (suspend (AttachmentManifest) -> Unit)? = null,
        nowMs: Long = clockSnapshot().first,
    ): BroadcastReceipt {
        require(group.isV2) { "Groups v2 required for single-ciphertext broadcast" }
        val current = ensureFullRoster(group)
        flushPendingV2Controls(store, this, current, blockedPeers, nowMs)
        if (message.attachments.isNotEmpty() && uploadAttachment != null) {
            for (manifest in message.attachments.take(GroupsV2Policy.MAX_ATTACHMENTS_PER_MESSAGE)) {
                uploadAttachment(manifest)
            }
        }
        distributeMissingSkdms(current, blockedPeers = blockedPeers, nowMs = nowMs)

        val ciphertext =
            withContext(workDispatcher) {
                senderKeys.encryptOrLoadPendingBroadcast(
                    groupId = current.id,
                    messageId = message.id,
                    expectedEpoch = current.epoch,
                    kind = "message",
                    plaintextProvider = {
                        val approvedRevision =
                            membership.currentInTransaction(current.id)?.revision
                                ?: message.membershipRevision
                        GroupsV2BroadcastCodec.buildBroadcastPayloadInTransaction(
                                account,
                                senderKeys.localDeviceId,
                                store,
                                current,
                                message,
                                approvedRevision,
                                nowMs,
                            )
                            .encode()
                    },
                    nowMs = nowMs,
                )
            }
        val attachmentIds =
            message.attachments
                .take(GroupsV2Policy.MAX_ATTACHMENTS_PER_MESSAGE)
                .flatMap { it.blobIds }
                .distinct()
                .take(BroadcastSendRequest.MAX_ATTACHMENT_IDS)
        val boundedMentions =
            mentionUserIds
                .filter { it != account }
                .distinct()
                .take(GroupsV2Policy.MAX_MENTIONS_PER_MESSAGE)

        val etiquette = message.features.etiquette
        val broadcastPlan =
            planBroadcastEtiquette(
                group = current,
                message = message,
                etiquette = etiquette,
                blockedPeers = blockedPeers,
            )

        val receipt =
            try {
                v2Api.sendBroadcast(
                    current.id,
                    BroadcastSendRequest(
                        messageId = message.id,
                        expectedEpoch = current.epoch,
                        kind = "message",
                        ciphertext = ciphertext,
                        attachmentIds = attachmentIds,
                        mentionUserIds = boundedMentions,
                        silent = broadcastPlan.silent,
                        createdAtMs = message.createdAt,
                        wakeBucketAtMs = broadcastPlan.wakeBucketAtMs,
                        deliveryMode = broadcastPlan.deliveryMode,
                        burstHoldSeconds = broadcastPlan.burstHoldSeconds,
                        memberWakeBucketsMs =
                            broadcastPlan.memberWakeBucketsMs.entries.associate { (k, v) ->
                                UUID.fromString(k) to v
                            },
                        memberDeliveryModes =
                            broadcastPlan.memberDeliveryModes.entries.associate { (k, v) ->
                                UUID.fromString(k) to v
                            },
                        memberBurstHoldSeconds =
                            broadcastPlan.memberBurstHoldSeconds.entries.associate { (k, v) ->
                                UUID.fromString(k) to v
                            },
                    ),
                )
            } catch (failure: ServiceFailure) {
                if (isTerminalBroadcastConflict(failure)) {
                    withContext(workDispatcher) {
                        senderKeys.clearPendingBroadcast(current.id, message.id)
                    }
                }
                throw failure
            }
        withContext(workDispatcher) {
            store.vault.transaction {
                senderKeys.clearPendingBroadcastInTransaction(current.id, message.id)
                if (!message.features.isNonTimelineEvent) {
                    ChatUsageCounter.groupAccepted(
                        store.vault,
                        message.id.toString(),
                        message.createdAt,
                    )
                }
                store.saveMessageInTransaction(
                    message.copy(delivery = GroupDelivery.ACCEPTED, broadcastSeq = receipt.seq)
                )
                advanceLocalCursorAfterOwnSendInTransaction(current.id, receipt.seq)
            }
        }
        return receipt
    }

    private suspend fun planBroadcastEtiquette(
        group: GroupSnapshot,
        message: GroupMessage,
        etiquette: EtiquettePayload?,
        blockedPeers: Set<UUID>,
    ): GroupBroadcastEtiquetteWirePlan {
        val baseSilent = message.silent || message.features.isNonTimelineEvent
        if (etiquette == null) {
            return GroupEtiquettePlanner.planBroadcast(
                etiquette = null,
                createdAtMs = message.createdAt,
                senderTz = "UTC",
                transportSilent = baseSilent,
            )
        }
        val (senderTz, memberInputs) =
            withContext(workDispatcher) {
                loadBroadcastEtiquetteContext(group, blockedPeers)
            }
        return GroupEtiquettePlanner.planBroadcast(
            etiquette = etiquette,
            createdAtMs = message.createdAt,
            senderTz = senderTz,
            members = memberInputs,
            transportSilent = baseSilent,
        )
    }

    private fun loadBroadcastEtiquetteContext(
        group: GroupSnapshot,
        blockedPeers: Set<UUID>,
    ): Pair<String, List<GroupBroadcastMemberEtiquetteInput>> =
        store.vault.transaction {
            val localTz =
                store.vault
                    .get("local", "routine-local")
                    ?.let { bytes ->
                        try {
                            GroupsStore.json(bytes).optString("tz")
                        } catch (_: Exception) {
                            null
                        }
                    }
                    ?.let(PeerTimezoneHint::normalizeZoneId) ?: java.time.ZoneId.systemDefault().id
            val trustedCtx = EtiquetteTrustContext(isTrusted = true)
            val inputs =
                group.members
                    .asSequence()
                    .filter { it.id != account && it.id !in blockedPeers }
                    .take(GroupEtiquettePlanner.MAX_MEMBER_OVERRIDES)
                    .mapNotNull { member ->
                        val pid = member.id.toString()
                        if (
                            store.vault.get("blocked", pid) != null ||
                                store.vault.get("peer-recovery-needed", pid) != null
                        ) {
                            return@mapNotNull null
                        }
                        val hint =
                            store.vault.get("peer-routine-hint", "direct:$pid")?.let { raw ->
                                PeerRoutineHint.parseWire(
                                        raw.toString(Charsets.UTF_8),
                                        trustedCtx,
                                    )
                                    ?.takeIf { it.enabled }
                            }
                        val tz =
                            hint?.tz
                                ?: store.vault.get("peer-timezone-hint", "direct:$pid")?.let { raw
                                    ->
                                    PeerTimezoneHint.parseJson(raw.toString(Charsets.UTF_8))?.tz
                                }
                        GroupBroadcastMemberEtiquetteInput(
                            memberId = pid,
                            tz = tz,
                            routineHint = hint,
                        )
                    }
                    .toList()
            localTz to inputs
        }

    /**
     * Never fast-forwards the local broadcast cursor past unsynced peer items. Advances to
     * [sentSeq] ONLY when already contiguous (`localCursor == sentSeq - 1`); otherwise leaves
     * `localCursor` intact (pinning even `0L`) so the next sync fetches and applies intervening
     * peer broadcasts/controls in order and deduplicates our own `sentSeq`.
     */
    private fun advanceLocalCursorAfterOwnSendInTransaction(groupId: UUID, sentSeq: Long) {
        val localCursor = senderKeys.broadcastCursorInTransaction(groupId)
        if (sentSeq == localCursor + 1L) {
            senderKeys.saveBroadcastCursorInTransaction(groupId, sentSeq)
        } else if (sentSeq > localCursor + 1L) {
            senderKeys.pinBroadcastCursorInTransaction(groupId, localCursor)
        }
    }

    /**
     * Broadcasts a compact hash-chained [CompactGroupControl] (`~260 B`) as a single Sender Key
     * ciphertext (`kind = "control"`). On `REMOVE` or `rotateSenderKey`, rotates local Sender Key
     * first so removed members cannot decrypt the rotated key or any future broadcast.
     */
    suspend fun sendCompactControl(
        group: GroupSnapshot,
        control: CompactGroupControl,
        blockedPeers: Set<UUID> = emptySet(),
        newJoinersForBootstrap: Set<UUID> = emptySet(),
        nowMs: Long = clockSnapshot().first,
        messageId: UUID = UUID.randomUUID(),
    ): BroadcastReceipt {
        require(group.isV2)
        val mustRotate =
            control.action == CompactGroupControlAction.REMOVE || control.rotateSenderKey
        if (mustRotate) {
            withContext(workDispatcher) {
                senderKeys.markRotationRequired(
                    group.id,
                    SenderKeyRotationReason.MEMBER_REMOVED.wire,
                )
            }
        }
        distributeMissingSkdms(
            group = group,
            blockedPeers = blockedPeers,
            bootstrapTargets = newJoinersForBootstrap,
            forceRotate = mustRotate,
            forceReason = if (mustRotate) SenderKeyRotationReason.MEMBER_REMOVED.wire else null,
            nowMs = nowMs,
        )
        val ciphertext =
            withContext(workDispatcher) {
                senderKeys.encryptOrLoadPendingBroadcast(
                    groupId = group.id,
                    messageId = messageId,
                    expectedEpoch = group.epoch,
                    kind = "control",
                    plaintextProvider = {
                        control.toCanonicalJson().toByteArray(Charsets.UTF_8)
                    },
                    nowMs = nowMs,
                )
            }
        val receipt =
            try {
                v2Api.sendBroadcast(
                    group.id,
                    BroadcastSendRequest(
                        messageId = messageId,
                        expectedEpoch = group.epoch,
                        kind = "control",
                        ciphertext = ciphertext,
                        silent = true,
                        createdAtMs = nowMs,
                    ),
                )
            } catch (failure: ServiceFailure) {
                if (isTerminalBroadcastConflict(failure)) {
                    withContext(workDispatcher) {
                        senderKeys.clearPendingBroadcast(group.id, messageId)
                    }
                }
                throw failure
            }
        withContext(workDispatcher) {
            store.vault.transaction {
                senderKeys.clearPendingBroadcastInTransaction(group.id, messageId)
                advanceLocalCursorAfterOwnSendInTransaction(group.id, receipt.seq)
            }
        }
        return receipt
    }

    private fun isTerminalBroadcastConflict(failure: ServiceFailure): Boolean =
        failure.status == 409 ||
            failure.code in
                setOf(
                    "group_request_conflict",
                    "group_epoch_changed",
                    "group_recipients_changed",
                    "group_unavailable",
                    "group_member_unavailable",
                )

    /**
     * Pulls ordered v2 broadcast ciphertexts above the local cursor, caches `group-approved` once
     * per batch, fails closed when unbootstrapped or conflicted, verifies every inner field inside
     * one atomic vault transaction on [workDispatcher], and ACKs the advanced cursor.
     */
    suspend fun syncGroupBroadcasts(
        group: GroupSnapshot,
        blockedPeers: Set<UUID> = emptySet(),
        nowMs: Long = clockSnapshot().first,
        onCommitted: (GroupMessage) -> Unit = {},
    ): List<GroupMessage> {
        if (!group.isV2) return emptyList()
        var current = group
        var cursor =
            withContext(workDispatcher) {
                senderKeys.broadcastCursorOrNull(current.id) ?: current.lastAckedSeq
            }
        var authState = withContext(workDispatcher) { loadSyncAuthState(current.id) }
        val newlyReceived = mutableListOf<GroupMessage>()
        val missingKeySenders = LinkedHashSet<UUID>()
        var missingKeyCount = 0
        var ignoredCount = 0

        for (pageIndex in 0 until MAX_SYNC_PAGES) {
            val page =
                v2Api.fetchBroadcast(
                    current.id,
                    afterSeq = cursor,
                    limit = GroupsV2Api.DEFAULT_BROADCAST_PAGE_LIMIT,
                )
            val maxPageEpoch =
                page.messages
                    .asSequence()
                    .filter { it.senderId != account && it.senderId !in blockedPeers }
                    .maxOfOrNull { it.epoch } ?: current.epoch
            if (maxPageEpoch > current.epoch) {
                suspendRunCatching { syncRosterDelta(current) }
                    .onSuccess { current = it }
                    .onFailure { error ->
                        logGroupsV2Warn(
                            "broadcast_delta_refresh_failed:${error.javaClass.simpleName}"
                        )
                    }
            }
            val pageDelivered =
                withContext(workDispatcher) {
                    val committedPage = mutableListOf<GroupMessage>()
                    for (item in page.messages) {
                        cursor = maxOf(cursor, item.seq)
                        if (item.senderId == account || item.senderId in blockedPeers) continue
                        val outcome =
                            processBroadcastItem(
                                group = current,
                                item = item,
                                authState = authState,
                                nowMs = nowMs,
                            )
                        when (outcome) {
                            is AtomicBroadcastOutcome.CommittedMessage -> {
                                senderKeys.removeQuarantined(current.id, item.seq)
                                committedPage += outcome.message
                            }
                            is AtomicBroadcastOutcome.ControlHandled -> {
                                senderKeys.removeQuarantined(current.id, item.seq)
                                authState = loadSyncAuthState(current.id)
                                val (replayed, nextAuth) =
                                    replayQuarantinedItems(current, authState, null, nowMs)
                                committedPage += replayed
                                authState = nextAuth
                            }
                            is AtomicBroadcastOutcome.MissingKey -> {
                                missingKeySenders += outcome.senderId
                                missingKeyCount++
                            }
                            is AtomicBroadcastOutcome.Duplicate ->
                                senderKeys.removeQuarantined(current.id, item.seq)
                            is AtomicBroadcastOutcome.Ignored -> ignoredCount++
                        }
                    }
                    committedPage
                }
            for (delivered in pageDelivered) {
                newlyReceived += delivered
                if (!delivered.features.isNonTimelineEvent) {
                    onCommitted(delivered)
                }
            }
            if (!page.hasMore || page.messages.isEmpty()) break
        }

        // Also replay any previously quarantined broadcasts whose Sender Key or bootstrap state
        // arrived while the group snapshot was not yet cached locally.
        val replayedPending =
            withContext(workDispatcher) {
                if (senderKeys.allQuarantined(current.id).isEmpty()) {
                    emptyList()
                } else {
                    replayQuarantinedItems(current, authState, null, nowMs).first
                }
            }
        for (delivered in replayedPending) {
            newlyReceived += delivered
            if (!delivered.features.isNonTimelineEvent) {
                onCommitted(delivered)
            }
        }

        logGroupsV2Info(
            "sync_summary gid=${current.id.toString().take(8)} committed=${newlyReceived.size} replayed=${replayedPending.size} missing_keys=$missingKeyCount ignored=$ignoredCount"
        )
        advanceAndAckBroadcastCursor(current.id, cursor, blockedPeers, nowMs)

        if (missingKeySenders.isNotEmpty()) {
            bootstrapRecovery.requestSkdmsThrottled(
                groupId = current.id,
                senderIds = missingKeySenders.toList(),
                epoch = current.epoch,
            )
        }
        return newlyReceived
    }

    private suspend fun advanceAndAckBroadcastCursor(
        groupId: UUID,
        cursor: Long,
        blockedPeers: Set<UUID>,
        nowMs: Long,
    ) {
        val (safeCursor, shouldAck) =
            withContext(workDispatcher) {
                store.vault.transaction {
                    val minUnresolvedSeq =
                        senderKeys.minUnresolvedBroadcastSeqInTransaction(
                            groupId = groupId,
                            blockedPeers = blockedPeers,
                            nowMs = nowMs,
                            highestObservedSeq = cursor,
                        )
                    val safe =
                        if (minUnresolvedSeq != null) {
                            minOf(cursor, (minUnresolvedSeq - 1L).coerceAtLeast(0L))
                        } else {
                            cursor
                        }
                    val saved = senderKeys.broadcastCursorOrNullInTransaction(groupId)
                    if (saved == null || safe > saved) {
                        senderKeys.saveBroadcastCursorInTransaction(groupId, safe)
                    }
                    val lastAcked = senderKeys.ackedBroadcastCursorOrNullInTransaction(groupId)
                    val ackNeeded = safe > 0L && (lastAcked == null || safe > lastAcked)
                    logGroupsV2Info(
                        "cursor_eval gid=${groupId.toString().take(8)} cursor=$cursor safe=$safe min_unresolved=${minUnresolvedSeq ?: -1} should_ack=$ackNeeded"
                    )
                    safe to ackNeeded
                }
            }
        if (shouldAck) {
            suspendRunCatching { v2Api.ackBroadcast(groupId, safeCursor) }
                .onSuccess {
                    withContext(workDispatcher) {
                        senderKeys.saveAckedBroadcastCursor(groupId, safeCursor)
                    }
                }
                .onFailure { error ->
                    logGroupsV2Warn("broadcast_ack_failed:${error.javaClass.simpleName}")
                }
        }
    }

    private fun loadSyncAuthState(groupId: UUID): BroadcastSyncAuthState =
        GroupsV2BroadcastCodec.loadSyncAuthState(store, membership, groupId)

    private fun processBroadcastItem(
        group: GroupSnapshot,
        item: BroadcastItem,
        authState: BroadcastSyncAuthState,
        nowMs: Long,
    ): AtomicBroadcastOutcome =
        GroupsV2BroadcastCodec.processIncomingBroadcast(
            account = account,
            store = store,
            membership = membership,
            senderKeys = senderKeys,
            group = group,
            item = item,
            authState = authState,
            nowMs = nowMs,
        )

    /**
     * Receives an incoming pairwise `group_kind == "skdm"` envelope, installs the sender's Sender
     * Key, strictly validates any initial-only [BootstrapRosterPacket] against the verified server
     * roster + admin/owner role, and replays eligible quarantined broadcasts atomically.
     *
     * Never writes `group-receipt` if `bootstrapFromPacketInTransaction` cannot complete against a
     * missing, compact, or stale snapshot; persists `group-pending-bootstrap` instead.
     */
    fun receiveSkdmEnvelope(
        item: GroupIncoming,
        group: GroupSnapshot?,
        nowMs: Long = clockSnapshot().first,
        onCommitted: (GroupMessage) -> Unit = {},
    ): List<GroupMessage> {
        val result = receiveSkdmEnvelopeInternal(item, group, nowMs)
        for (msg in result.recovered) {
            if (!msg.features.isNonTimelineEvent) onCommitted(msg)
        }
        return result.recovered
    }

    private data class SkdmReceiveResult(
        val recovered: List<GroupMessage>,
        val updatedGroup: GroupSnapshot?,
        val hasPendingBootstrap: Boolean,
        val hadIncomingBootstrap: Boolean,
    )

    private fun receiveSkdmEnvelopeInternal(
        item: GroupIncoming,
        group: GroupSnapshot?,
        nowMs: Long,
    ): SkdmReceiveResult {
        val opened =
            senderKeys.openIncomingSkdmEnvelope(
                item = item,
                autoAcceptUnverifiedLargeGroup = group?.largeRoomBehavior?.isLargeGroup == true,
                deferBootstrapReceipt = true,
            )
                ?: return SkdmReceiveResult(
                    emptyList(),
                    updatedGroup = null,
                    hasPendingBootstrap = senderKeys.pendingBootstraps(item.group).isNotEmpty(),
                    hadIncomingBootstrap = false,
                )

        val activeGroup =
            group?.takeIf { !it.isCompactSummary && it.members.isNotEmpty() }
                ?: store.snapshots().firstOrNull {
                    it.id == item.group && !it.isCompactSummary && it.members.isNotEmpty()
                }
                ?: group

        val hadIncomingBootstrap = opened.bootstrapPacket != null
        var bootstrapResult: PendingBootstrapApplyResult? = null
        opened.bootstrapPacket?.let {
            if (activeGroup != null) {
                bootstrapResult =
                    bootstrapRecovery.applyPendingBootstrapWithSnapshot(
                        groupId = item.group,
                        snapshot = activeGroup,
                        discardPermanentFailures = false,
                        nowMs = nowMs,
                    )
            }
        }
        val appliedBootstrap = bootstrapResult
        if (appliedBootstrap != null && appliedBootstrap.bootstrapped) {
            return SkdmReceiveResult(
                recovered = appliedBootstrap.recovered,
                updatedGroup = appliedBootstrap.snapshot,
                hasPendingBootstrap = senderKeys.pendingBootstraps(item.group).isNotEmpty(),
                hadIncomingBootstrap = hadIncomingBootstrap,
            )
        }

        if (activeGroup == null) {
            return SkdmReceiveResult(
                emptyList(),
                updatedGroup = null,
                hasPendingBootstrap = senderKeys.pendingBootstraps(item.group).isNotEmpty(),
                hadIncomingBootstrap = hadIncomingBootstrap,
            )
        }
        val authState = loadSyncAuthState(item.group)
        val (recovered, _) =
            replayQuarantinedItems(
                activeGroup = activeGroup,
                initialAuthState = authState,
                onlySenderId = opened.senderId,
                nowMs = nowMs,
            )
        return SkdmReceiveResult(
            recovered = recovered,
            updatedGroup = null,
            hasPendingBootstrap = senderKeys.pendingBootstraps(item.group).isNotEmpty(),
            hadIncomingBootstrap = hadIncomingBootstrap,
        )
    }

    /**
     * Suspend SKDM receiver that refreshes the full group roster (`sinceEpoch = null`) whenever a
     * pending [BootstrapRosterPacket] cannot validate against the cached snapshot, eliminating the
     * RC5 Gate 4e stale-snapshot / drain-before-refresh failure.
     */
    suspend fun receiveSkdmEnvelopeAndRefresh(
        item: GroupIncoming,
        group: GroupSnapshot?,
        nowMs: Long = clockSnapshot().first,
        onGroupUpdated: (GroupSnapshot) -> Unit = {},
        onCommitted: (GroupMessage) -> Unit = {},
    ): List<GroupMessage> {
        val initial =
            withContext(workDispatcher) { receiveSkdmEnvelopeInternal(item, group, nowMs) }
        initial.updatedGroup?.let(onGroupUpdated)
        for (msg in initial.recovered) {
            if (!msg.features.isNonTimelineEvent) onCommitted(msg)
        }
        if (!initial.hasPendingBootstrap) return initial.recovered
        if (!initial.hadIncomingBootstrap && !bootstrapRecovery.canRefreshDetailNow(item.group)) {
            return initial.recovered
        }
        val fresh =
            bootstrapRecovery.fetchFullDetailThrottled(item.group) ?: return initial.recovered
        val refreshed =
            try {
                withContext(workDispatcher) {
                    val previous = group ?: store.snapshots().firstOrNull { it.id == item.group }
                    bootstrapRecovery.detectDepartureBeforeRefresh(previous, fresh)
                    bootstrapRecovery.applyPendingBootstrapWithSnapshot(
                        groupId = item.group,
                        snapshot = fresh,
                        discardPermanentFailures = true,
                        nowMs = nowMs,
                    )
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: IllegalArgumentException) {
                logGroupsV2Warn("skdm_bootstrap_refresh_rejected:${error.javaClass.simpleName}")
                return initial.recovered
            }
        if (refreshed.bootstrapped || (group == null || fresh.epoch >= group.epoch)) {
            val savedEpoch =
                withContext(workDispatcher) {
                    store.snapshots().firstOrNull { it.id == refreshed.snapshot.id }?.epoch
                }
            if (savedEpoch == null || refreshed.snapshot.epoch >= savedEpoch) {
                onGroupUpdated(refreshed.snapshot)
            }
        }
        for (msg in refreshed.recovered) {
            if (!msg.features.isNonTimelineEvent) onCommitted(msg)
        }
        return initial.recovered + refreshed.recovered
    }

    suspend fun pollAndRespondPendingSkdmRequests(
        groupsById: Map<UUID, GroupSnapshot>,
        blockedPeers: Set<UUID>,
    ) {
        val pending = suspendRunCatching {
            v2Api.pendingSkdmRequests()
        }
            .onFailure { error ->
                logGroupsV2Warn("pending_skdm_poll_failed:${error.javaClass.simpleName}")
            }
            .getOrDefault(emptyList())
        for (req in pending) {
            val group = groupsById[req.groupId] ?: continue
            if (!group.isV2 || req.requesterId == account || req.requesterId in blockedPeers) {
                continue
            }
            val blockedInVault =
                withContext(workDispatcher) {
                    store.vault.transaction {
                        store.vault.get("blocked", req.requesterId.toString()) != null
                    }
                }
            if (blockedInVault) continue
            suspendRunCatching { handleSkdmRequested(group, req.requesterId, blockedPeers) }
                .onFailure { error ->
                    logGroupsV2Warn("skdm_request_handle_failed:${error.javaClass.simpleName}")
                }
        }
    }

    private fun replayQuarantinedItems(
        activeGroup: GroupSnapshot,
        initialAuthState: BroadcastSyncAuthState,
        onlySenderId: UUID?,
        nowMs: Long,
    ): Pair<List<GroupMessage>, BroadcastSyncAuthState> =
        GroupsV2BroadcastCodec.replayQuarantinedItems(
            account = account,
            store = store,
            membership = membership,
            senderKeys = senderKeys,
            activeGroup = activeGroup,
            initialAuthState = initialAuthState,
            onlySenderId = onlySenderId,
            nowMs = nowMs,
        )

    /** Responds to a WebSocket `skdm_requested` wakeup by re-sending our SKDM to the requester. */
    suspend fun handleSkdmRequested(
        group: GroupSnapshot,
        requesterId: UUID,
        blockedPeers: Set<UUID> = emptySet(),
    ): Boolean {
        if (!group.isV2 || requesterId == account || requesterId in blockedPeers) return false
        val blockedInVault =
            withContext(workDispatcher) {
                store.vault.transaction {
                    store.vault.get("blocked", requesterId.toString()) != null
                }
            }
        if (blockedInVault) return false
        withContext(workDispatcher) { senderKeys.invalidateDistributedPeer(group.id, requesterId) }
        val refreshed = suspendRunCatching {
            syncRosterDelta(group)
        }
            .onFailure { error ->
                logGroupsV2Warn("skdm_delta_refresh_failed:${error.javaClass.simpleName}")
            }
            .getOrDefault(group)
        val mintedControl =
            if (refreshed.manages(account)) {
                withContext(workDispatcher) {
                    suspendRunCatching {
                        store.vault.transaction {
                            GroupsV2InviteAuth.reconcileAuthorizedInviteJoinersInTransaction(
                                vault = store.vault,
                                membership = membership,
                                senderKeys = senderKeys,
                                group = refreshed,
                                account = account,
                                cachedSnapshot = group,
                                nowMs = clockSnapshot().first,
                            )
                        }
                    }
                        .getOrNull()
                }
            } else {
                null
            }
        val summary =
            distributeMissingSkdms(
                group = refreshed,
                blockedPeers = blockedPeers,
                onlyTargets = setOf(requesterId),
                bootstrapTargets =
                    if (refreshed.manages(account)) setOf(requesterId) else emptySet(),
            )
        if (mintedControl != null) {
            suspendRunCatching {
                flushPendingV2Controls(
                    store = store,
                    v2 = this,
                    group = refreshed,
                    blockedPeers = blockedPeers,
                    nowMs = clockSnapshot().first,
                )
            }
        }
        return summary.deliveredCount > 0
    }

    /**
     * Evaluates one-way `1 -> 2` protocol negotiation and triggers `POST
     * /v1/groups/{id}/upgrade-v2` when all active devices support v2.
     */
    suspend fun maybeUpgradeToV2(
        group: GroupSnapshot,
        serverProtocolVersion: Int,
        activeMemberDeviceVersions: List<Int>? = null,
    ): GroupSnapshot? {
        if (group.isV2 || serverProtocolVersion < GroupProtocolNegotiation.PROTOCOL_V2) return null
        if (activeMemberDeviceVersions != null) {
            val decision =
                GroupProtocolNegotiation.evaluateUpgrade(
                    currentVersion = group.protocolVersion,
                    activeMemberDeviceVersions = activeMemberDeviceVersions,
                )
            if (!decision.eligibleForUpgrade) return null
        }
        return try {
            val upgraded = v2Api.upgradeToV2(group.id)
            withContext(workDispatcher) {
                val resolved = resolveTitle(upgraded, group.title)
                store.save(resolved)
                resolved
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: ServiceFailure) {
            if (failure.code in setOf("group_upgrade_not_ready", "groups_not_available")) null
            else throw failure
        }
    }

    /** Persists notification push tier (`all` / `mentions` / `muted`) on server and locally. */
    suspend fun setPushLevel(group: GroupSnapshot, level: GroupPushLevel): GroupSnapshot {
        val persisted = v2Api.setPushLevel(group.id, level)
        val updated = group.copy(pushLevel = persisted)
        withContext(workDispatcher) {
            store.preferences(group.id) { it.copy(muted = persisted == GroupPushLevel.MUTED) }
            store.save(updated)
        }
        return updated
    }

    /**
     * Persists per-group receiver etiquette (`default` / `next_open` / `silent` / `hold_burst` with
     * `90..180s` hold window) via `PUT /v1/groups/{id}/push-level`.
     */
    suspend fun setGroupEtiquette(
        group: GroupSnapshot,
        etiquette: GroupEtiquettePreference,
    ): GroupSnapshot {
        val normalized = etiquette.normalized()
        val result = v2Api.setGroupEtiquette(groupId = group.id, etiquette = normalized)
        val updated =
            group.copy(
                pushLevel = result.pushLevel,
                etiquetteMode = result.etiquette.mode,
                burstHoldSeconds = result.etiquette.effectiveBurstHoldSeconds,
            )
        withContext(workDispatcher) { store.save(updated) }
        return updated
    }

    /**
     * Batch-approves up to 50 pending invite-link join requests in 1 atomic epoch bump, then
     * broadcasts 1 epoch-free compact `ADD` control + sends `SKDM` + `BootstrapRosterPacket`.
     */
    suspend fun approveJoinRequests(
        group: GroupSnapshot,
        joinRequestIds: List<UUID>,
        blockedPeers: Set<UUID> = emptySet(),
        nowMs: Long = clockSnapshot().first,
    ): GroupSnapshot {
        val batch = joinRequestIds.distinct().take(GroupsV2Api.MAX_JOIN_APPROVAL_BATCH)
        require(batch.isNotEmpty())
        val full = ensureFullRoster(group)
        val approvedIds =
            full.joinRequests.filter { it.id in batch }.mapTo(LinkedHashSet()) { it.userId }
        val updated =
            v2Api.approveJoinRequests(
                groupId = full.id,
                requestId = UUID.randomUUID(),
                expectedEpoch = full.epoch,
                joinRequestIds = batch,
            )
        val (resolved, control) =
            withContext(workDispatcher) {
                val res = resolveTitle(updated, full.title).also { store.save(it) }
                res to
                    GroupsV2BroadcastCodec.buildAndApplyJoinApproveControl(
                        account,
                        store,
                        membership,
                        full,
                        res,
                        approvedIds,
                    )
            }
        if (control != null) {
            flushPendingV2Controls(store, this, resolved, blockedPeers, nowMs)
        }
        return resolved
    }

    suspend fun declineJoinRequest(group: GroupSnapshot, joinRequestId: UUID): GroupSnapshot {
        val nextEpoch =
            v2Api.declineJoinRequest(group.id, joinRequestId, UUID.randomUUID(), group.epoch)
        val updated =
            group.copy(
                epoch = maxOf(group.epoch, nextEpoch),
                joinRequests = group.joinRequests.filter { it.id != joinRequestId },
            )
        withContext(workDispatcher) { store.save(updated) }
        return updated
    }

    private fun buildBootstrapZlib(group: GroupSnapshot, keyGeneration: Int): ByteArray? =
        GroupsV2BroadcastCodec.buildBootstrapZlib(group, membership, store, keyGeneration)

    private fun resolveTitle(raw: GroupSnapshot, fallbackTitle: String): GroupSnapshot =
        GroupsV2BroadcastCodec.resolveTitle(raw, fallbackTitle, store)

    companion object {
        private const val TAG = "GroupsV2Coordinator"
        private const val MAX_SYNC_PAGES = 50

        private fun logGroupsV2Warn(detail: String) {
            runCatching { Log.w(TAG, detail) }
        }

        private fun logGroupsV2Info(detail: String) {
            runCatching { Log.i(TAG, detail) }
        }
    }
}
