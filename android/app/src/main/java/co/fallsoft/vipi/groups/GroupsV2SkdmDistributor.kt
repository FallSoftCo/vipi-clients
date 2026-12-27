package co.fallsoft.vipi.groups

import android.util.Log
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.crypto.PeerIdentityChanged
import co.fallsoft.vipi.transport.ServiceFailure
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal data class SkdmDistributionRequest(
    val blockedPeers: Set<UUID>,
    val onlyTargets: Set<UUID>?,
    val bootstrapTargets: Set<UUID>,
    val forceRotate: Boolean,
    val forceReason: String?,
    val nowMs: Long,
)

/**
 * Best-effort, non-blocking SKDM distribution collaborator for [GroupsV2Coordinator].
 *
 * Persists per-`(groupId, userId, deviceId)` skip/backoff metadata so blocked or offline peers
 * never trigger repeated key-claim or re-encrypt storms. All crypto runs on [workDispatcher].
 */
internal class GroupsV2SkdmDistributor(
    private val v2ApiProvider: () -> GroupsV2Api,
    private val store: GroupsStore,
    private val membership: GroupsMembership,
    private val senderKeys: GroupsV2SenderKeys,
    private val workDispatcher: CoroutineDispatcher,
    private val onPeerRecoveryNeeded: (UUID) -> Unit,
    private val ensureFullRoster: suspend (GroupSnapshot) -> GroupSnapshot,
    private val syncRosterDelta: suspend (GroupSnapshot) -> GroupSnapshot,
    private val buildBootstrapZlib: (GroupSnapshot, Int) -> ByteArray?,
) {
    private val v2Api: GroupsV2Api
        get() = v2ApiProvider()

    private data class DistributionPlan(
        val prepared: LocalSenderKeyPrepared,
        val missing: List<GroupMember>,
        val needKeyClaim: List<GroupMember>,
        val bootstrapZlib: ByteArray?,
        val effectiveBootstrapTargets: Set<UUID>,
        val effectiveOnlyTargets: Set<UUID>?,
    )

    suspend fun distributeMissingSkdms(
        group: GroupSnapshot,
        request: SkdmDistributionRequest,
    ): SkdmDistributionSummary =
        distributeMissingSkdmsInternal(group = group, request = request, allowEpochRetry = true)

    private suspend fun distributeMissingSkdmsInternal(
        group: GroupSnapshot,
        request: SkdmDistributionRequest,
        allowEpochRetry: Boolean,
    ): SkdmDistributionSummary {
        val full = ensureFullRoster(group)
        val plan = prepareDistributionPlan(full, request)
        val prepared = plan.prepared
        val missing = plan.missing
        val needKeyClaim = plan.needKeyClaim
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
                bootstrapZlib = plan.bootstrapZlib,
                bootstrapTargets = plan.effectiveBootstrapTargets,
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
                } catch (failure: Exception) {
                    logWarn("skdm_upload_failed:${failure.javaClass.simpleName}")
                    localFailures += recordBatchUploadFailure(batch, backoffSkips)
                    continue
                }
            recordSkdmBatchOutcome(
                groupId = full.id,
                epoch = full.epoch,
                bootstrappedTargets =
                    if (plan.bootstrapZlib != null) plan.effectiveBootstrapTargets else emptySet(),
                result = result,
                deviceByMember = deviceByMember,
                blockedSkips = blockedSkips,
                backoffSkips = backoffSkips,
            )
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
        val refreshed =
            suspendRunCatching { syncRosterDelta(full) }
                .onFailure { error ->
                    logWarn("skdm_epoch_retry_delta_failed:${error.javaClass.simpleName}")
                }
                .getOrNull() ?: return null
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
    ): DistributionPlan =
        withContext(workDispatcher) {
            val prep =
                senderKeys.ensureLocalSenderKey(
                    groupId = full.id,
                    nowMs = request.nowMs,
                    forceRotate = request.forceRotate,
                    forceReason = request.forceReason,
                )
            val isManager = full.manages(store.vault.account)
            val bootstrapZlib: ByteArray? =
                if (isManager) buildBootstrapZlib(full, prep.meta.keyGeneration) else null
            val effectiveBootstrapTargets = LinkedHashSet<UUID>(request.bootstrapTargets)
            val catchUpPeers =
                if (isManager) {
                    store.vault.transaction {
                        val priorApprovedEpoch = membership.storedEpochInTransaction(full.id)
                        senderKeys.peersNeedingBootstrapInTransaction(
                            groupId = full.id,
                            rosterMembers = full.members,
                            blockedPeers = request.blockedPeers,
                            currentEpoch = full.epoch,
                            priorApprovedEpoch = priorApprovedEpoch,
                        )
                    }
                } else {
                    emptySet()
                }
            if (bootstrapZlib != null) {
                effectiveBootstrapTargets.addAll(catchUpPeers)
            } else if (request.bootstrapTargets.isNotEmpty()) {
                // Local approved roster doesn't match server yet (back-to-back approveJoin race):
                // persist these peers so the next matching approval/send delivers a full packet.
                store.vault.transaction {
                    senderKeys.markBootstrapNeededPeersInTransaction(
                        full.id,
                        request.bootstrapTargets,
                    )
                }
            }
            // Always re-deliver SKDM to effectiveBootstrapTargets so an earlier non-bootstrapping
            // skdm_requested reply or stale-epoch SKDM never starves a valid bootstrap packet.
            if (bootstrapZlib != null) {
                for (peerId in effectiveBootstrapTargets) {
                    senderKeys.invalidateDistributedPeer(full.id, peerId)
                }
            }
            val effectiveOnlyTargets =
                request.onlyTargets?.let { only ->
                    if (bootstrapZlib != null && catchUpPeers.isNotEmpty()) {
                        only + catchUpPeers
                    } else {
                        only
                    }
                }
            val targets =
                senderKeys.missingDistributionTargets(
                    groupId = full.id,
                    rosterMembers = full.members,
                    blockedPeers = request.blockedPeers,
                    onlyTargets = effectiveOnlyTargets,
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
            DistributionPlan(
                prepared = prep,
                missing = targets,
                needKeyClaim = claimsNeeded,
                bootstrapZlib = bootstrapZlib,
                effectiveBootstrapTargets = effectiveBootstrapTargets,
                effectiveOnlyTargets = effectiveOnlyTargets,
            )
        }

    private suspend fun recordSkdmBatchOutcome(
        groupId: UUID,
        epoch: Int,
        bootstrappedTargets: Set<UUID>,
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
        val deliveredBootstraps =
            if (bootstrappedTargets.isEmpty()) emptySet()
            else deliveredMap.keys.intersect(bootstrappedTargets)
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
        withContext(workDispatcher) {
            senderKeys.recordDelivered(
                groupId = groupId,
                deliveredDevices = deliveredMap,
                epoch = epoch,
                bootstrappedPeers = deliveredBootstraps,
            )
        }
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
                } catch (failure: Exception) {
                    logWarn("key_claim_failed:${failure.javaClass.simpleName}")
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
                            suspendRunCatching { bundle.uuid("user_id") }
                                .onFailure { error ->
                                    logWarn(
                                        "key_claim_bundle_bad_uuid:${error.javaClass.simpleName}"
                                    )
                                }
                                .getOrNull() ?: continue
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
                                    deviceByMember[peerId]?.let { dev ->
                                        backoffSkips +=
                                            Triple(
                                                peerId,
                                                dev,
                                                SkdmPeerSkipState.REASON_IDENTITY_CHANGED,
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
        bootstrapZlib: ByteArray?,
        bootstrapTargets: Set<UUID>,
        claimSkippedIds: Set<UUID>,
        backoffSkips: MutableList<Triple<UUID, UUID, String>>,
        nowMs: Long,
    ): Pair<List<Pair<GroupMember, JSONObject>>, Int> =
        withContext(workDispatcher) {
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
                    .onFailure { error ->
                        logWarn("skdm_seal_failed:${error.javaClass.simpleName}")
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

    private companion object {
        const val TAG = "GroupsV2Coordinator"

        fun logWarn(detail: String) {
            runCatching { Log.w(TAG, detail) }
        }
    }
}
