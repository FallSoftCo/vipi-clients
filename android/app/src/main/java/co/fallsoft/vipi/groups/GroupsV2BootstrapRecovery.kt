package co.fallsoft.vipi.groups

import android.os.SystemClock
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.transport.ServiceFailure
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/*
 * GroupsV2BootstrapRecovery — durable pending-bootstrap retry, throttled auto-bootstrap
 * requests from active owner/admin members, quarantined sender re-requests, and shared
 * per-group/per-sender rate limiting across bootstrap, sync, and detail-refresh paths.
 */
internal data class PendingBootstrapApplyResult(
    val snapshot: GroupSnapshot,
    val bootstrapped: Boolean,
    val recovered: List<GroupMessage> = emptyList(),
)

private sealed class BootstrapPrecheck {
    data object Ready : BootstrapPrecheck()

    data object RejectPermanent : BootstrapPrecheck()

    data object Defer : BootstrapPrecheck()
}

internal class GroupsV2BootstrapRecovery(
    private val account: UUID,
    private val api: GroupsAPI,
    private val store: GroupsStore,
    private val membership: GroupsMembership,
    private val senderKeys: GroupsV2SenderKeys,
    private val workDispatcher: CoroutineDispatcher,
    private val monoClockMs: () -> Long = ::defaultMonotonicClockMs,
    private val wallClockMs: () -> Long = System::currentTimeMillis,
) {
    private val lastAutoBootstrapMonoMs = ConcurrentHashMap<UUID, Long>()
    private val lastAutoBootstrapEpoch = ConcurrentHashMap<UUID, Int>()
    private val lastQuarantineRequestMonoMs = ConcurrentHashMap<UUID, Long>()
    private val lastQuarantineRequestEpoch = ConcurrentHashMap<UUID, Int>()
    private val lastSenderRequestMonoMs = ConcurrentHashMap<Pair<UUID, UUID>, Long>()
    private val lastSenderRequestEpoch = ConcurrentHashMap<Pair<UUID, UUID>, Int>()
    private val lastDetailRefreshMonoMs = ConcurrentHashMap<UUID, Long>()
    private val lastDetailRefreshStatus = ConcurrentHashMap<UUID, Int>()
    private val pendingSyncGroups = ConcurrentHashMap.newKeySet<UUID>()

    private fun isWithinWindow(last: Long?, nowMono: Long, windowMs: Long): Boolean =
        last != null && nowMono >= last && nowMono - last < windowMs

    private fun isThrottled(
        map: ConcurrentHashMap<UUID, Long>,
        epochMap: ConcurrentHashMap<UUID, Int>,
        groupId: UUID,
        epoch: Int?,
        nowMono: Long,
    ): Boolean {
        if (epoch != null && epoch > (epochMap[groupId] ?: 0)) return false
        return isWithinWindow(map[groupId], nowMono, REQUEST_THROTTLE_MS)
    }

    fun isBootstrapSyncPending(groupId: UUID): Boolean {
        if (!pendingSyncGroups.contains(groupId)) return false
        val last = lastAutoBootstrapMonoMs[groupId] ?: return false
        val nowMono = monoClockMs()
        if (!isWithinWindow(last, nowMono, REQUEST_THROTTLE_MS)) {
            pendingSyncGroups.remove(groupId)
            return false
        }
        return true
    }

    fun clearGroup(groupId: UUID) {
        lastAutoBootstrapMonoMs.remove(groupId)
        lastAutoBootstrapEpoch.remove(groupId)
        lastQuarantineRequestMonoMs.remove(groupId)
        lastQuarantineRequestEpoch.remove(groupId)
        lastDetailRefreshMonoMs.remove(groupId)
        lastDetailRefreshStatus.remove(groupId)
        pendingSyncGroups.remove(groupId)
        lastSenderRequestMonoMs.keys.removeIf { it.first == groupId }
        lastSenderRequestEpoch.keys.removeIf { it.first == groupId }
    }

    fun clearAll() {
        lastAutoBootstrapMonoMs.clear()
        lastAutoBootstrapEpoch.clear()
        lastQuarantineRequestMonoMs.clear()
        lastQuarantineRequestEpoch.clear()
        lastSenderRequestMonoMs.clear()
        lastSenderRequestEpoch.clear()
        lastDetailRefreshMonoMs.clear()
        lastDetailRefreshStatus.clear()
        pendingSyncGroups.clear()
    }

    internal fun canRefreshDetailNow(groupId: UUID): Boolean {
        val last = lastDetailRefreshMonoMs[groupId] ?: return true
        val status = lastDetailRefreshStatus[groupId]
        val window =
            if (status in TERMINAL_DETAIL_STATUSES) DETAIL_REFRESH_TERMINAL_BACKOFF_MS
            else DETAIL_REFRESH_BACKOFF_MS
        return !isWithinWindow(last, monoClockMs(), window)
    }

    internal suspend fun fetchFullDetailThrottled(
        groupId: UUID,
        force: Boolean = false,
    ): GroupSnapshot? {
        if (!force && !canRefreshDetailNow(groupId)) return null
        val nowMono = monoClockMs()
        lastDetailRefreshMonoMs[groupId] = nowMono
        return try {
            val delta = api.v2.detailDelta(groupId, sinceEpoch = null)
            lastDetailRefreshStatus.remove(groupId)
            (delta as? GroupDetailDeltaResult.Full)?.snapshot
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: ServiceFailure) {
            lastDetailRefreshStatus[groupId] = failure.status
            null
        } catch (_: Exception) {
            lastDetailRefreshStatus.remove(groupId)
            null
        }
    }

    private fun precheckBootstrap(
        groupId: UUID,
        record: PendingBootstrapRecord,
        packet: BootstrapRosterPacket,
        snapshot: GroupSnapshot,
        discardPermanentFailures: Boolean,
    ): BootstrapPrecheck {
        val hasFullRoster = !snapshot.isCompactSummary && snapshot.members.isNotEmpty()
        val canDiscardSnapshotMismatch =
            discardPermanentFailures && hasFullRoster && snapshot.epoch >= packet.epoch
        return store.vault.transaction {
            val existing = membership.currentInTransaction(groupId)
            if (!membership.canBootstrapInTransaction(groupId, snapshot, packet.epoch)) {
                return@transaction if (canDiscardSnapshotMismatch && existing != null) {
                    BootstrapPrecheck.RejectPermanent
                } else {
                    BootstrapPrecheck.Defer
                }
            }
            val validationError =
                try {
                    membership.validateBootstrapPacketInTransaction(
                        packet = packet,
                        authenticatedSender = record.senderId,
                        serverGroup = snapshot,
                    )
                    null
                } catch (err: IllegalArgumentException) {
                    err
                }
            if (validationError == null) {
                BootstrapPrecheck.Ready
            } else if (canDiscardSnapshotMismatch) {
                BootstrapPrecheck.RejectPermanent
            } else {
                BootstrapPrecheck.Defer
            }
        }
    }

    internal fun applyPendingBootstrapWithSnapshot(
        groupId: UUID,
        snapshot: GroupSnapshot,
        discardPermanentFailures: Boolean,
        nowMs: Long,
    ): PendingBootstrapApplyResult {
        val pending = senderKeys.pendingBootstraps(groupId)
        if (pending.isEmpty()) return PendingBootstrapApplyResult(snapshot, bootstrapped = false)
        var bootstrapped = false
        var latestSnap = snapshot
        for (record in pending) {
            val packet = runCatching { record.decodePacket() }.getOrNull()
            if (packet == null) {
                store.vault.transaction {
                    senderKeys.commitSkdmReceiptAndClearPendingInTransaction(
                        groupId,
                        record.envelopeId,
                    )
                }
                continue
            }
            when (precheckBootstrap(groupId, record, packet, snapshot, discardPermanentFailures)) {
                BootstrapPrecheck.RejectPermanent -> {
                    store.vault.transaction {
                        senderKeys.commitSkdmReceiptAndClearPendingInTransaction(
                            groupId,
                            record.envelopeId,
                        )
                    }
                    // If the discarded packet was from an older epoch (back-to-back approveJoin),
                    // clear bootstrap throttle so the member immediately requests a fresh packet.
                    if (snapshot.epoch > packet.epoch) {
                        lastAutoBootstrapMonoMs.remove(groupId)
                        lastAutoBootstrapEpoch.remove(groupId)
                        lastSenderRequestMonoMs.keys.removeIf { it.first == groupId }
                        lastSenderRequestEpoch.keys.removeIf { it.first == groupId }
                        pendingSyncGroups.remove(groupId)
                    }
                }
                BootstrapPrecheck.Defer -> Unit
                BootstrapPrecheck.Ready -> {
                    // Commit authorization, title resolution, snapshot save, receipt, and pending
                    // cleanup in ONE flat transaction with NO inner runCatching so any save or
                    // concurrent-epoch failure rolls back atomically without writing group-receipt.
                    val committedSnap =
                        store.vault.transaction {
                            membership.bootstrapFromPacketInTransaction(
                                packet = packet,
                                authenticatedSender = record.senderId,
                                serverGroup = snapshot,
                            )
                            val resolved =
                                GroupTitleCrypto.resolveInTransaction(snapshot, store.vault)
                            val titled =
                                if (resolved.title.isEmpty()) {
                                    resolved.copy(
                                        title = snapshot.title.ifEmpty { "Encrypted group" }
                                    )
                                } else {
                                    resolved
                                }
                            store.saveInTransaction(titled)
                            senderKeys.commitSkdmReceiptAndClearPendingInTransaction(
                                groupId = groupId,
                                envelopeId = record.envelopeId,
                                clearAllForGroup = true,
                            )
                            titled
                        }
                    latestSnap = committedSnap
                    bootstrapped = true
                    lastAutoBootstrapMonoMs.remove(groupId)
                    lastAutoBootstrapEpoch.remove(groupId)
                    pendingSyncGroups.remove(groupId)
                    break
                }
            }
        }
        val recovered =
            if (bootstrapped) {
                val authState = GroupsV2BroadcastCodec.loadSyncAuthState(store, membership, groupId)
                GroupsV2BroadcastCodec.replayQuarantinedItems(
                        account = account,
                        store = store,
                        membership = membership,
                        senderKeys = senderKeys,
                        activeGroup = latestSnap,
                        initialAuthState = authState,
                        onlySenderId = null,
                        nowMs = nowMs,
                    )
                    .first
            } else {
                emptyList()
            }
        return PendingBootstrapApplyResult(latestSnap, bootstrapped, recovered)
    }

    internal fun detectDepartureBeforeRefresh(previous: GroupSnapshot?, fresh: GroupSnapshot) {
        GroupsV2BroadcastCodec.detectDepartureAndMarkRotation(
            membership = membership,
            senderKeys = senderKeys,
            previous = previous,
            next = fresh,
        )
    }

    suspend fun retryAllPendingBootstraps(
        groupsById: Map<UUID, GroupSnapshot>,
        nowMs: Long,
        onGroupUpdated: (GroupSnapshot) -> Unit,
        onCommitted: (GroupMessage) -> Unit,
    ) {
        val pendingGroupIds =
            withContext(workDispatcher) {
                senderKeys.pendingBootstraps().mapTo(LinkedHashSet()) { it.groupId }
            }
        for (gid in pendingGroupIds) {
            val cached = groupsById[gid]
            val fresh = fetchFullDetailThrottled(gid)
            val target = fresh ?: cached ?: continue
            val result =
                try {
                    withContext(workDispatcher) {
                        if (fresh != null) {
                            val previous = cached ?: store.snapshots().firstOrNull { it.id == gid }
                            detectDepartureBeforeRefresh(previous, fresh)
                        }
                        applyPendingBootstrapWithSnapshot(
                            groupId = gid,
                            snapshot = target,
                            discardPermanentFailures = fresh != null,
                            nowMs = nowMs,
                        )
                    }
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: IllegalArgumentException) {
                    // Concurrent epoch bump or stale snapshot rejected during commit; keep pending
                    // intact and continue retrying other groups.
                    continue
                }
            val shouldNotify =
                result.bootstrapped ||
                    (fresh != null && (cached == null || fresh.epoch >= cached.epoch))
            if (shouldNotify) {
                try {
                    onGroupUpdated(result.snapshot)
                } catch (_: IllegalArgumentException) {
                    continue
                }
            }
            for (msg in result.recovered) {
                if (!msg.features.isNonTimelineEvent) onCommitted(msg)
            }
        }
    }

    suspend fun requestSkdmsThrottled(
        groupId: UUID,
        senderIds: List<UUID>,
        force: Boolean = false,
        epoch: Int? = null,
    ): Boolean {
        val distinct = senderIds.asSequence().filter { it != account }.distinct().toList()
        if (distinct.isEmpty()) return false
        val unblocked =
            withContext(workDispatcher) {
                store.vault.transaction {
                    distinct.filter { store.vault.get("blocked", it.toString()) == null }
                }
            }
        if (unblocked.isEmpty()) return false
        val nowMono = monoClockMs()
        val toSend =
            if (force) unblocked
            else
                unblocked.filter { sid ->
                    val key = groupId to sid
                    val epochAdvanced = epoch != null && epoch > (lastSenderRequestEpoch[key] ?: 0)
                    epochAdvanced ||
                        !isWithinWindow(lastSenderRequestMonoMs[key], nowMono, REQUEST_THROTTLE_MS)
                }
        if (toSend.isEmpty()) return false
        for (sid in toSend) {
            val key = groupId to sid
            lastSenderRequestMonoMs[key] = nowMono
            if (epoch != null && epoch > 0) {
                lastSenderRequestEpoch[key] = epoch
            }
        }
        var sent = false
        for (chunk in toSend.chunked(GroupsV2Api.MAX_SKDM_REQUEST_SENDERS)) {
            if (suspendRunCatching { api.v2.requestSkdm(groupId, chunk) }.isSuccess) {
                sent = true
            }
        }
        return sent
    }

    suspend fun requestBootstrapIfNeeded(
        group: GroupSnapshot,
        blockedPeers: Set<UUID>,
        force: Boolean = false,
    ): Boolean {
        if (!group.isV2) return false
        val needsBootstrap =
            withContext(workDispatcher) {
                store.vault.transaction {
                    membership.currentInTransaction(group.id) == null &&
                        store.vault.get("group-membership-conflict", group.id.toString()) == null
                }
            }
        if (!needsBootstrap) {
            lastAutoBootstrapMonoMs.remove(group.id)
            lastAutoBootstrapEpoch.remove(group.id)
            pendingSyncGroups.remove(group.id)
            return false
        }
        val nowMono = monoClockMs()
        if (
            !force &&
                isThrottled(
                    lastAutoBootstrapMonoMs,
                    lastAutoBootstrapEpoch,
                    group.id,
                    group.epoch,
                    nowMono,
                )
        ) {
            return false
        }
        val full =
            if (!group.isCompactSummary && group.members.isNotEmpty()) group
            else fetchFullDetailThrottled(group.id) ?: return false
        val targets =
            full.members
                .asSequence()
                .filter {
                    it.id != account &&
                        it.role in setOf(GroupRole.OWNER, GroupRole.ADMIN) &&
                        it.device != null &&
                        it.id !in blockedPeers
                }
                .map { it.id }
                .distinct()
                .toList()
        if (targets.isEmpty()) return false
        lastAutoBootstrapMonoMs[group.id] = nowMono
        lastAutoBootstrapEpoch[group.id] = maxOf(group.epoch, full.epoch)
        pendingSyncGroups.add(group.id)
        return requestSkdmsThrottled(
            full.id,
            targets,
            force = force,
            epoch = maxOf(group.epoch, full.epoch),
        )
    }

    suspend fun rerequestQuarantinedSenders(
        group: GroupSnapshot,
        blockedPeers: Set<UUID>,
        force: Boolean = false,
    ): Boolean {
        if (!group.isV2) return false
        val eligible =
            withContext(workDispatcher) {
                store.vault.transaction {
                    membership.currentInTransaction(group.id) != null &&
                        store.vault.get("group-membership-conflict", group.id.toString()) == null
                }
            }
        if (!eligible) return false
        val nowMs = wallClockMs()
        val senders =
            withContext(workDispatcher) {
                val quarantined = senderKeys.allQuarantined(group.id)
                val candidates =
                    quarantined
                        .asSequence()
                        .filter { q ->
                            q.quarantinedAtMs <= 0L ||
                                nowMs - q.quarantinedAtMs < GroupsV2SenderKeys.QUARANTINE_TTL_MS
                        }
                        .map { it.senderId }
                        .filter { it != account && it !in blockedPeers }
                        .distinct()
                        .toList()
                if (candidates.isEmpty()) emptyList()
                else
                    store.vault.transaction {
                        candidates.filter { store.vault.get("blocked", it.toString()) == null }
                    }
            }
        if (senders.isEmpty()) return false
        val nowMono = monoClockMs()
        if (
            !force &&
                isThrottled(
                    lastQuarantineRequestMonoMs,
                    lastQuarantineRequestEpoch,
                    group.id,
                    group.epoch,
                    nowMono,
                )
        ) {
            return false
        }
        lastQuarantineRequestMonoMs[group.id] = nowMono
        lastQuarantineRequestEpoch[group.id] = group.epoch
        return requestSkdmsThrottled(group.id, senders, force = force, epoch = group.epoch)
    }

    companion object {
        internal const val REQUEST_THROTTLE_MS = 60_000L
        internal const val DETAIL_REFRESH_BACKOFF_MS = 20_000L
        internal const val DETAIL_REFRESH_TERMINAL_BACKOFF_MS = 300_000L
        private val TERMINAL_DETAIL_STATUSES = setOf(403, 404)

        internal fun defaultMonotonicClockMs(): Long =
            runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L).takeIf { it > 0L }
                ?: (System.nanoTime() / 1_000_000L)
    }
}

internal fun clearActiveAuthorizationForRejoinPostCommit(
    account: UUID,
    store: GroupsStore,
    membership: GroupsMembership,
    senderKeys: GroupsV2SenderKeys,
    bootstrapRecovery: GroupsV2BootstrapRecovery,
    snapshot: GroupSnapshot,
    wasActive: Boolean,
    previousEpoch: Int?,
) {
    val cleared =
        store.vault.transaction {
            val existing = membership.currentInTransaction(snapshot.id)
            val storedEpoch = membership.storedEpochInTransaction(snapshot.id)
            val selfJoinedEpoch = snapshot.members.firstOrNull { it.id == account }?.joinedEpoch
            val alreadyBootstrappedCurrentJoin =
                wasActive &&
                    existing != null &&
                    existing.contains(account) &&
                    (storedEpoch ?: previousEpoch ?: 0) >= snapshot.epoch &&
                    (selfJoinedEpoch == null ||
                        storedEpoch == null ||
                        selfJoinedEpoch <= storedEpoch)
            if (!alreadyBootstrappedCurrentJoin) {
                membership.clearActiveAuthorizationInTransaction(snapshot.id)
                senderKeys.purgeGroupInTransaction(snapshot.id)
                true
            } else {
                false
            }
        }
    if (cleared) {
        bootstrapRecovery.clearGroup(snapshot.id)
    }
}
