package co.fallsoft.vipi.groups

import co.fallsoft.vipi.app.LaunchFeedback
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.crypto.PeerIdentityChanged
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.transport.ServerClock
import co.fallsoft.vipi.transport.ServiceFailure
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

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
     *
     * Persists per-`(groupId, userId, deviceId)` skip/backoff metadata so blocked or offline peers
     * never trigger repeated key-claim or re-encrypt storms. All crypto runs on [workDispatcher].
     */
    private data class SkdmDistributionRequest(
        val blockedPeers: Set<UUID>,
        val onlyTargets: Set<UUID>?,
        val bootstrapTargets: Set<UUID>,
        val forceRotate: Boolean,
        val forceReason: String?,
        val nowMs: Long,
    )

    suspend fun distributeMissingSkdms(
        group: GroupSnapshot,
        blockedPeers: Set<UUID> = emptySet(),
        onlyTargets: Set<UUID>? = null,
        bootstrapTargets: Set<UUID> = emptySet(),
        forceRotate: Boolean = false,
        forceReason: String? = null,
        nowMs: Long = clockSnapshot().first,
    ): SkdmDistributionSummary =
        distributeMissingSkdmsInternal(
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
            allowEpochRetry = true,
        )

    private suspend fun distributeMissingSkdmsInternal(
        group: GroupSnapshot,
        request: SkdmDistributionRequest,
        allowEpochRetry: Boolean,
    ): SkdmDistributionSummary {
        val full = ensureFullRoster(group)
        val (prepared, missing, needKeyClaim) = prepareDistributionPlan(full, request)
        if (missing.isEmpty()) return SkdmDistributionSummary(prepared.rotated, 0, 0, 0, 0)

        val deviceByMember = full.members.mapNotNull { m -> m.device?.let { m.id to it } }.toMap()
        val blockedSkips = mutableListOf<Triple<UUID, UUID, String>>()
        val backoffSkips = mutableListOf<Triple<UUID, UUID, String>>()
        val claimSkippedIds = HashSet<UUID>()
        var localFailures =
            claimMissingGroupSessions(
                groupId = full.id,
                needKeyClaim = needKeyClaim,
                deviceByMember = deviceByMember,
                largeGroupAutoAccept = full.largeRoomBehavior.isLargeGroup,
                blockedSkips = blockedSkips,
                backoffSkips = backoffSkips,
                claimSkippedIds = claimSkippedIds,
            )

        val (sealedPairs, sealFailures) =
            sealMissingSkdmEnvelopes(
                full = full,
                prepared = prepared,
                missing = missing,
                bootstrapTargets = request.bootstrapTargets,
                claimSkippedIds = claimSkippedIds,
                backoffSkips = backoffSkips,
                nowMs = request.nowMs,
            )
        localFailures += sealFailures

        var deliveredCount = 0
        var skippedBlockedCount = 0
        var skippedStaleCount = 0
        for (batch in sealedPairs.chunked(GroupsV2Api.MAX_SKDM_BATCH)) {
            val result =
                try {
                    v2Api.sendSkdmBatch(
                        groupId = full.id,
                        epoch = full.epoch,
                        envelopes = batch.map { it.second },
                        createdAtMs = request.nowMs,
                    )
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (failure: ServiceFailure) {
                    if (
                        failure.code == "stale_group_epoch" || failure.code == "group_epoch_changed"
                    ) {
                        flushPendingPeerSkips(full.id, blockedSkips, backoffSkips, request.nowMs)
                        val prior =
                            SkdmDistributionSummary(
                                prepared.rotated,
                                deliveredCount,
                                skippedBlockedCount,
                                skippedStaleCount,
                                localFailures,
                            )
                        val retried =
                            if (allowEpochRetry) {
                                retryDistributionAfterStaleEpoch(full, request, prior)
                            } else null
                        if (retried != null) return retried
                        // Never poison per-peer exponential backoff on stale_group_epoch!
                        localFailures += batch.size
                        break
                    }
                    localFailures += recordBatchUploadFailure(batch, backoffSkips)
                    continue
                } catch (_: Exception) {
                    localFailures += recordBatchUploadFailure(batch, backoffSkips)
                    continue
                }
            recordSkdmBatchOutcome(full.id, result, deviceByMember, blockedSkips, backoffSkips)
            deliveredCount += result.delivered.size
            skippedBlockedCount += result.skippedBlocked.size
            skippedStaleCount += result.skippedStaleDevice.size
        }

        flushPendingPeerSkips(full.id, blockedSkips, backoffSkips, request.nowMs)

        return SkdmDistributionSummary(
            rotated = prepared.rotated,
            deliveredCount = deliveredCount,
            skippedBlockedCount = skippedBlockedCount,
            skippedStaleCount = skippedStaleCount,
            failedLocalCount = localFailures,
        )
    }

    private fun recordBatchUploadFailure(
        batch: List<Pair<GroupMember, JSONObject>>,
        backoffSkips: MutableList<Triple<UUID, UUID, String>>,
    ): Int {
        batch.forEach { (m, _) ->
            m.device?.let { backoffSkips += Triple(m.id, it, "skdm_upload_error") }
        }
        return batch.size
    }

    private suspend fun retryDistributionAfterStaleEpoch(
        full: GroupSnapshot,
        request: SkdmDistributionRequest,
        prior: SkdmDistributionSummary,
    ): SkdmDistributionSummary? {
        val refreshed = suspendRunCatching { syncRosterDelta(full) }.getOrNull() ?: return null
        val retry =
            distributeMissingSkdmsInternal(
                group = refreshed,
                request = request.copy(forceRotate = false, forceReason = null),
                allowEpochRetry = false,
            )
        return SkdmDistributionSummary(
            rotated = prior.rotated || retry.rotated,
            deliveredCount = prior.deliveredCount + retry.deliveredCount,
            skippedBlockedCount = prior.skippedBlockedCount + retry.skippedBlockedCount,
            skippedStaleCount = prior.skippedStaleCount + retry.skippedStaleCount,
            failedLocalCount = prior.failedLocalCount + retry.failedLocalCount,
        )
    }

    private suspend fun prepareDistributionPlan(
        full: GroupSnapshot,
        request: SkdmDistributionRequest,
    ): Triple<LocalSenderKeyPrepared, List<GroupMember>, List<GroupMember>> =
        withContext(workDispatcher) {
            val prep =
                senderKeys.ensureLocalSenderKey(
                    groupId = full.id,
                    nowMs = request.nowMs,
                    forceRotate = request.forceRotate,
                    forceReason = request.forceReason,
                )
            val targets =
                senderKeys.missingDistributionTargets(
                    groupId = full.id,
                    rosterMembers = full.members,
                    blockedPeers = request.blockedPeers,
                    onlyTargets = request.onlyTargets,
                    nowMs = request.nowMs,
                )
            val claimsNeeded =
                if (targets.isEmpty()) {
                    emptyList()
                } else {
                    store.vault.transaction {
                        targets.filter { member ->
                            val targetDevice = member.device?.toString()
                            !senderKeys.backend.containsPeerSessionInTransaction(member.id) ||
                                store.vault
                                    .get("peer-device", member.id.toString())
                                    ?.toString(Charsets.UTF_8) != targetDevice
                        }
                    }
                }
            Triple(prep, targets, claimsNeeded)
        }

    private suspend fun recordSkdmBatchOutcome(
        groupId: UUID,
        result: SkdmBatchResult,
        deviceByMember: Map<UUID, UUID>,
        blockedSkips: MutableList<Triple<UUID, UUID, String>>,
        backoffSkips: MutableList<Triple<UUID, UUID, String>>,
    ) {
        val deliveredMap = LinkedHashMap<UUID, UUID>(result.delivered.size)
        for (uid in result.delivered) {
            val dev = deviceByMember[uid] ?: continue
            deliveredMap[uid] = dev
        }
        for (uid in result.skippedBlocked) {
            deviceByMember[uid]?.let {
                blockedSkips += Triple(uid, it, SkdmPeerSkipState.REASON_BLOCKED)
            }
        }
        for (uid in result.skippedStaleDevice) {
            deviceByMember[uid]?.let {
                backoffSkips += Triple(uid, it, SkdmPeerSkipState.REASON_STALE_DEVICE)
            }
        }
        withContext(workDispatcher) { senderKeys.recordDelivered(groupId, deliveredMap) }
    }

    private suspend fun claimMissingGroupSessions(
        groupId: UUID,
        needKeyClaim: List<GroupMember>,
        deviceByMember: Map<UUID, UUID>,
        largeGroupAutoAccept: Boolean,
        blockedSkips: MutableList<Triple<UUID, UUID, String>>,
        backoffSkips: MutableList<Triple<UUID, UUID, String>>,
        claimSkippedIds: MutableSet<UUID>,
    ): Int {
        var localFailures = 0
        for (chunk in needKeyClaim.chunked(GroupsV2Api.MAX_KEY_CLAIM_BATCH)) {
            val claims = chunk.map { it.id to UUID.randomUUID() }
            val claimed =
                try {
                    v2Api.claimGroupKeys(groupId, claims)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    localFailures += chunk.size
                    chunk.forEach { m ->
                        m.device?.let { backoffSkips += Triple(m.id, it, "key_claim_error") }
                    }
                    continue
                }
            val requestByUser = claims.toMap()
            localFailures +=
                withContext(workDispatcher) {
                    var failed = 0
                    for (bundle in claimed.bundles) {
                        val peerId =
                            suspendRunCatching { bundle.uuid("user_id") }.getOrNull() ?: continue
                        val reqId = requestByUser[peerId] ?: continue
                        suspendRunCatching {
                            senderKeys.backend.establishGroupPeer(
                                peer = peerId,
                                requestID = reqId,
                                response = bundle,
                                autoAcceptUnverifiedChange = largeGroupAutoAccept,
                            )
                        }
                            .onFailure { failure ->
                                failed++
                                if (failure is PeerIdentityChanged) {
                                    claimSkippedIds += peerId
                                    store.vault.transaction {
                                        store.vault.put(
                                            "peer-recovery-needed",
                                            peerId.toString(),
                                            byteArrayOf(1),
                                        )
                                    }
                                    onPeerRecoveryNeeded(peerId)
                                } else {
                                    deviceByMember[peerId]?.let { dev ->
                                        backoffSkips +=
                                            Triple(
                                                peerId,
                                                dev,
                                                SkdmPeerSkipState.REASON_LOCAL_ERROR,
                                            )
                                    }
                                }
                            }
                    }
                    failed
                }
            for (skipped in claimed.skipped) {
                localFailures++
                claimSkippedIds += skipped.userId
                val dev = deviceByMember[skipped.userId] ?: continue
                if (skipped.reason == SkdmPeerSkipState.REASON_BLOCKED) {
                    blockedSkips += Triple(skipped.userId, dev, SkdmPeerSkipState.REASON_BLOCKED)
                } else {
                    backoffSkips += Triple(skipped.userId, dev, skipped.reason)
                }
            }
        }
        return localFailures
    }

    private suspend fun sealMissingSkdmEnvelopes(
        full: GroupSnapshot,
        prepared: LocalSenderKeyPrepared,
        missing: List<GroupMember>,
        bootstrapTargets: Set<UUID>,
        claimSkippedIds: Set<UUID>,
        backoffSkips: MutableList<Triple<UUID, UUID, String>>,
        nowMs: Long,
    ): Pair<List<Pair<GroupMember, JSONObject>>, Int> =
        withContext(workDispatcher) {
            val bootstrapZlib: ByteArray? =
                if (bootstrapTargets.isNotEmpty()) {
                    buildBootstrapZlib(full, prepared.meta.keyGeneration)
                } else null
            val sealed = ArrayList<Pair<GroupMember, JSONObject>>(missing.size)
            var failed = 0
            for (member in missing) {
                if (member.id in claimSkippedIds) continue
                val deviceId = member.device ?: continue
                if (!senderKeys.backend.hasPeerSession(member.id)) {
                    failed++
                    backoffSkips +=
                        Triple(member.id, deviceId, SkdmPeerSkipState.REASON_LOCAL_ERROR)
                    continue
                }
                val env = suspendRunCatching {
                    senderKeys.sealSkdmEnvelope(
                        groupId = full.id,
                        epoch = full.epoch,
                        recipientUserId = member.id,
                        recipientDeviceId = deviceId,
                        skdmBytes = prepared.skdmBytes,
                        bootstrapPacketZlib =
                            if (member.id in bootstrapTargets) bootstrapZlib else null,
                        nowMs = nowMs,
                        keyGeneration = prepared.meta.keyGeneration,
                    )
                }
                    .getOrNull()
                if (env != null) {
                    sealed += member to env
                } else {
                    failed++
                    backoffSkips +=
                        Triple(member.id, deviceId, SkdmPeerSkipState.REASON_LOCAL_ERROR)
                }
            }
            sealed to failed
        }

    private suspend fun flushPendingPeerSkips(
        groupId: UUID,
        blockedSkips: MutableList<Triple<UUID, UUID, String>>,
        backoffSkips: MutableList<Triple<UUID, UUID, String>>,
        nowMs: Long,
    ) {
        if (blockedSkips.isEmpty() && backoffSkips.isEmpty()) return
        withContext(workDispatcher) {
            // Record transient backoffs first so terminal blocked skips always take precedence.
            senderKeys.recordPeerSkips(groupId, backoffSkips, blocked = false, nowMs = nowMs)
            senderKeys.recordPeerSkips(groupId, blockedSkips, blocked = true, nowMs = nowMs)
        }
        blockedSkips.clear()
        backoffSkips.clear()
    }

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
                        silent = message.silent || message.features.isNonTimelineEvent,
                        createdAtMs = message.createdAt,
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
                    LaunchFeedback.groupAccepted(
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
                suspendRunCatching { syncRosterDelta(current) }.onSuccess { current = it }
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
                            is AtomicBroadcastOutcome.CommittedMessage ->
                                committedPage += outcome.message
                            is AtomicBroadcastOutcome.ControlHandled -> {
                                authState = loadSyncAuthState(current.id)
                                val (replayed, nextAuth) =
                                    replayQuarantinedItems(current, authState, null, nowMs)
                                committedPage += replayed
                                authState = nextAuth
                            }
                            is AtomicBroadcastOutcome.MissingKey ->
                                missingKeySenders += outcome.senderId
                            is AtomicBroadcastOutcome.Duplicate,
                            is AtomicBroadcastOutcome.Ignored -> Unit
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

        advanceAndAckBroadcastCursor(current.id, cursor, blockedPeers, nowMs)

        if (missingKeySenders.isNotEmpty()) {
            bootstrapRecovery.requestSkdmsThrottled(current.id, missingKeySenders.toList())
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
                    val minControlSeq =
                        senderKeys.minUnresolvedControlSeqInTransaction(
                            groupId,
                            blockedPeers,
                            nowMs,
                        )
                    val safe =
                        if (minControlSeq != null) {
                            minOf(cursor, (minControlSeq - 1L).coerceAtLeast(0L))
                        } else {
                            cursor
                        }
                    val saved = senderKeys.broadcastCursorOrNullInTransaction(groupId)
                    if (saved == null || safe > saved) {
                        senderKeys.saveBroadcastCursorInTransaction(groupId, safe)
                    }
                    val lastAcked = senderKeys.ackedBroadcastCursorOrNullInTransaction(groupId)
                    safe to (safe > 0L && (lastAcked == null || safe > lastAcked))
                }
            }
        if (shouldAck) {
            suspendRunCatching { v2Api.ackBroadcast(groupId, safeCursor) }
                .onSuccess {
                    withContext(workDispatcher) {
                        senderKeys.saveAckedBroadcastCursor(groupId, safeCursor)
                    }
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
            } catch (_: IllegalArgumentException) {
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
        val pending = suspendRunCatching { v2Api.pendingSkdmRequests() }.getOrDefault(emptyList())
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
    ) {
        if (!group.isV2 || requesterId == account || requesterId in blockedPeers) return
        val blockedInVault =
            withContext(workDispatcher) {
                store.vault.transaction {
                    store.vault.get("blocked", requesterId.toString()) != null
                }
            }
        if (blockedInVault) return
        withContext(workDispatcher) { senderKeys.invalidateDistributedPeer(group.id, requesterId) }
        val refreshed = suspendRunCatching { syncRosterDelta(group) }.getOrDefault(group)
        distributeMissingSkdms(
            group = refreshed,
            blockedPeers = blockedPeers,
            onlyTargets = setOf(requesterId),
            bootstrapTargets = if (refreshed.manages(account)) setOf(requesterId) else emptySet(),
        )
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
        private const val MAX_SYNC_PAGES = 50
    }
}
