package co.fallsoft.vipi.groups

import co.fallsoft.vipi.app.LaunchFeedback
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.media.AttachmentManifest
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
    private val core: MessagingCore,
    private val membership: GroupsMembership,
    val senderKeys: GroupsV2SenderKeys = GroupsV2SenderKeys(store.vault, core.store, core),
    private val workDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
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

    internal fun detectDepartureAndMarkRotation(previous: GroupSnapshot?, next: GroupSnapshot) {
        if (!next.isV2) return
        if (next.isCompactSummary) {
            val priorCount =
                previous?.effectiveMemberCount ?: membership.current(next.id)?.members?.size
            val epochAdvanced = previous != null && next.epoch > previous.epoch
            val countShrank = priorCount != null && next.effectiveMemberCount < priorCount
            if (countShrank || epochAdvanced) {
                senderKeys.markRotationRequired(
                    next.id,
                    SenderKeyRotationReason.MEMBER_REMOVED.wire,
                )
            }
            return
        }
        val nextIds = next.members.mapTo(HashSet()) { it.id }
        val prevFullIds =
            previous
                ?.takeIf { !it.isCompactSummary && it.members.isNotEmpty() }
                ?.members
                ?.mapTo(HashSet()) { it.id }
        val approvedIds = membership.current(next.id)?.members?.mapTo(HashSet()) { it.id }
        val knownPrevIds =
            when {
                prevFullIds != null && approvedIds != null -> prevFullIds + approvedIds
                prevFullIds != null -> prevFullIds
                approvedIds != null -> approvedIds
                else -> null
            }
        if (knownPrevIds == null) {
            if (
                previous?.isCompactSummary == true || senderKeys.meta(next.id)?.hasLocalKey == true
            ) {
                senderKeys.markRotationRequired(
                    next.id,
                    SenderKeyRotationReason.MEMBER_REMOVED.wire,
                )
            }
            return
        }
        if ((knownPrevIds - nextIds).isNotEmpty()) {
            senderKeys.markRotationRequired(next.id, SenderKeyRotationReason.MEMBER_REMOVED.wire)
        }
    }

    /**
     * Best-effort, non-blocking SKDM distribution to every active roster member whose current
     * `device_id` has not yet received our active Sender Key.
     *
     * Persists per-`(groupId, userId, deviceId)` skip/backoff metadata so blocked or offline peers
     * never trigger repeated key-claim or re-encrypt storms. All crypto runs on [workDispatcher].
     */
    suspend fun distributeMissingSkdms(
        group: GroupSnapshot,
        blockedPeers: Set<UUID> = emptySet(),
        onlyTargets: Set<UUID>? = null,
        bootstrapTargets: Set<UUID> = emptySet(),
        forceRotate: Boolean = false,
        forceReason: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): SkdmDistributionSummary {
        val full = ensureFullRoster(group)
        val (prepared, missing, needKeyClaim) =
            withContext(workDispatcher) {
                val prep =
                    senderKeys.ensureLocalSenderKey(
                        groupId = full.id,
                        nowMs = nowMs,
                        forceRotate = forceRotate,
                        forceReason = forceReason,
                    )
                val targets =
                    senderKeys.missingDistributionTargets(
                        groupId = full.id,
                        rosterMembers = full.members,
                        blockedPeers = blockedPeers,
                        onlyTargets = onlyTargets,
                        nowMs = nowMs,
                    )
                val claimsNeeded =
                    if (targets.isEmpty()) {
                        emptyList()
                    } else {
                        store.vault.transaction {
                            targets.filter { member ->
                                val targetDevice = member.device?.toString()
                                !core.store.containsSession(
                                    GroupsV2SenderKeys.senderAddress(member.id)
                                ) ||
                                    store.vault
                                        .get("peer-device", member.id.toString())
                                        ?.toString(Charsets.UTF_8) != targetDevice
                            }
                        }
                    }
                Triple(prep, targets, claimsNeeded)
            }
        if (missing.isEmpty()) {
            return SkdmDistributionSummary(prepared.rotated, 0, 0, 0, 0)
        }

        val largeGroupAutoAccept = full.largeRoomBehavior.isLargeGroup
        val deviceByMember = full.members.mapNotNull { m -> m.device?.let { m.id to it } }.toMap()
        var localFailures = 0
        val blockedSkips = mutableListOf<Triple<UUID, UUID, String>>()
        val backoffSkips = mutableListOf<Triple<UUID, UUID, String>>()

        for (chunk in needKeyClaim.chunked(GroupsV2Api.MAX_KEY_CLAIM_BATCH)) {
            val claims = chunk.map { it.id to UUID.randomUUID() }
            val claimed =
                try {
                    v2Api.claimGroupKeys(full.id, claims)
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
            val chunkFailures =
                withContext(workDispatcher) {
                    var failed = 0
                    for (bundle in claimed.bundles) {
                        val peerId = runCatching { bundle.uuid("user_id") }.getOrNull() ?: continue
                        val reqId = requestByUser[peerId] ?: continue
                        runCatching {
                            core.keys.establishGroupPeer(
                                peer = peerId,
                                requestID = reqId,
                                response = bundle,
                                autoAcceptUnverifiedChange = largeGroupAutoAccept,
                            )
                        }
                            .onFailure {
                                failed++
                                deviceByMember[peerId]?.let { dev ->
                                    backoffSkips +=
                                        Triple(peerId, dev, SkdmPeerSkipState.REASON_LOCAL_ERROR)
                                }
                            }
                    }
                    failed
                }
            localFailures += chunkFailures
            for (skipped in claimed.skipped) {
                localFailures++
                val dev = deviceByMember[skipped.userId] ?: continue
                if (skipped.reason == SkdmPeerSkipState.REASON_BLOCKED) {
                    blockedSkips += Triple(skipped.userId, dev, SkdmPeerSkipState.REASON_BLOCKED)
                } else {
                    backoffSkips += Triple(skipped.userId, dev, skipped.reason)
                }
            }
        }

        val (sealedPairs, sealFailures) =
            withContext(workDispatcher) {
                val bootstrapZlib: ByteArray? =
                    if (bootstrapTargets.isNotEmpty()) {
                        buildBootstrapZlib(full, prepared.meta.keyGeneration)
                    } else null
                val sealed = ArrayList<Pair<GroupMember, JSONObject>>(missing.size)
                var failed = 0
                for (member in missing) {
                    val deviceId = member.device ?: continue
                    if (!core.hasSession(member.id)) {
                        failed++
                        backoffSkips +=
                            Triple(member.id, deviceId, SkdmPeerSkipState.REASON_LOCAL_ERROR)
                        continue
                    }
                    val env = runCatching {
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
                        createdAtMs = nowMs,
                    )
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    localFailures += batch.size
                    batch.forEach { (m, _) ->
                        m.device?.let { backoffSkips += Triple(m.id, it, "skdm_upload_error") }
                    }
                    continue
                }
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
            withContext(workDispatcher) { senderKeys.recordDelivered(full.id, deliveredMap) }
            deliveredCount += result.delivered.size
            skippedBlockedCount += result.skippedBlocked.size
            skippedStaleCount += result.skippedStaleDevice.size
        }

        if (blockedSkips.isNotEmpty() || backoffSkips.isNotEmpty()) {
            withContext(workDispatcher) {
                senderKeys.recordPeerSkips(full.id, blockedSkips, blocked = true, nowMs = nowMs)
                senderKeys.recordPeerSkips(full.id, backoffSkips, blocked = false, nowMs = nowMs)
            }
        }

        return SkdmDistributionSummary(
            rotated = prepared.rotated,
            deliveredCount = deliveredCount,
            skippedBlockedCount = skippedBlockedCount,
            skippedStaleCount = skippedStaleCount,
            failedLocalCount = localFailures,
        )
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
        nowMs: Long = System.currentTimeMillis(),
    ): BroadcastReceipt {
        require(group.isV2) { "Groups v2 required for single-ciphertext broadcast" }
        val current = ensureFullRoster(group)
        if (message.attachments.isNotEmpty() && uploadAttachment != null) {
            for (manifest in message.attachments.take(GroupsV2Policy.MAX_ATTACHMENTS_PER_MESSAGE)) {
                uploadAttachment(manifest)
            }
        }
        distributeMissingSkdms(current, blockedPeers = blockedPeers, nowMs = nowMs)

        val ciphertext =
            withContext(workDispatcher) {
                val approvedRevision =
                    membership.current(current.id)?.revision ?: message.membershipRevision
                val payload =
                    buildBroadcastPayload(
                        group = current,
                        message = message,
                        approvedRevision = approvedRevision,
                        nowMs = nowMs,
                    )
                senderKeys.encryptBroadcast(current.id, payload.encode(), nowMs)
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
        withContext(workDispatcher) {
            store.vault.transaction {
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
                senderKeys.saveBroadcastCursorInTransaction(current.id, receipt.seq)
            }
        }
        return receipt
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
        nowMs: Long = System.currentTimeMillis(),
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
                val clear = control.toCanonicalJson().toByteArray(Charsets.UTF_8)
                senderKeys.encryptBroadcast(group.id, clear, nowMs)
            }
        return v2Api.sendBroadcast(
            group.id,
            BroadcastSendRequest(
                messageId = UUID.randomUUID(),
                expectedEpoch = group.epoch,
                kind = "control",
                ciphertext = ciphertext,
                silent = true,
                createdAtMs = nowMs,
            ),
        )
    }

    /**
     * Pulls ordered v2 broadcast ciphertexts above the local cursor, caches `group-approved` once
     * per batch, fails closed when unbootstrapped or conflicted, verifies every inner field inside
     * one atomic vault transaction on [workDispatcher], and ACKs the advanced cursor.
     */
    suspend fun syncGroupBroadcasts(
        group: GroupSnapshot,
        blockedPeers: Set<UUID> = emptySet(),
        nowMs: Long = System.currentTimeMillis(),
        onCommitted: (GroupMessage) -> Unit = {},
    ): List<GroupMessage> {
        if (!group.isV2) return emptyList()
        var current = group
        var cursor =
            withContext(workDispatcher) {
                maxOf(senderKeys.broadcastCursor(current.id), current.lastAckedSeq)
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
                runCatching { syncRosterDelta(current) }.onSuccess { current = it }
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
                            is AtomicBroadcastOutcome.ControlHandled ->
                                authState = loadSyncAuthState(current.id)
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

        val shouldAck =
            withContext(workDispatcher) {
                if (cursor > senderKeys.broadcastCursor(current.id)) {
                    senderKeys.saveBroadcastCursor(current.id, cursor)
                    true
                } else false
            }
        if (shouldAck) {
            runCatching { v2Api.ackBroadcast(current.id, cursor) }
        }

        if (missingKeySenders.isNotEmpty()) {
            for (chunk in
                missingKeySenders.toList().chunked(GroupsV2Api.MAX_SKDM_REQUEST_SENDERS)) {
                runCatching { v2Api.requestSkdm(current.id, chunk) }
            }
        }
        return newlyReceived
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
     */
    fun receiveSkdmEnvelope(
        item: GroupIncoming,
        group: GroupSnapshot?,
        nowMs: Long = System.currentTimeMillis(),
        onCommitted: (GroupMessage) -> Unit = {},
    ): List<GroupMessage> {
        val opened =
            senderKeys.openIncomingSkdmEnvelope(
                item = item,
                autoAcceptUnverifiedLargeGroup = group?.largeRoomBehavior?.isLargeGroup == true,
            ) ?: return emptyList()

        val activeGroup =
            group?.takeIf { !it.isCompactSummary && it.members.isNotEmpty() }
                ?: store.snapshots().firstOrNull { it.id == item.group }
                ?: group

        var bootstrappedNow = false
        opened.bootstrapPacket?.let { packet ->
            store.vault.transaction {
                // Unconditionally ignore bootstrap_roster_zlib whenever group is already
                // bootstrapped! Ongoing updates MUST come only via authorized CompactGroupControl.
                if (membership.currentInTransaction(item.group) == null && activeGroup != null) {
                    runCatching {
                        membership.bootstrapFromPacketInTransaction(
                            packet = packet,
                            authenticatedSender = opened.senderId,
                            serverGroup = activeGroup,
                        )
                        bootstrappedNow = true
                    }
                }
            }
        }

        if (activeGroup == null) return emptyList()
        var authState = loadSyncAuthState(item.group)
        if (
            authState.hasConflict || authState.approved == null || account !in authState.approvedIds
        ) {
            return emptyList()
        }
        val quarantined =
            if (bootstrappedNow) senderKeys.allQuarantined(item.group)
            else senderKeys.quarantinedForSender(item.group, opened.senderId)
        val recovered = mutableListOf<GroupMessage>()
        for (q in quarantined) {
            if (q.senderId !in authState.approvedIds) continue
            val broadcastItem = GroupsV2BroadcastCodec.toBroadcastItem(q)
            when (
                val outcome = processBroadcastItem(activeGroup, broadcastItem, authState, nowMs)
            ) {
                is AtomicBroadcastOutcome.CommittedMessage -> {
                    recovered += outcome.message
                    if (!outcome.message.features.isNonTimelineEvent) onCommitted(outcome.message)
                    senderKeys.removeQuarantined(q.groupId, q.seq)
                }
                is AtomicBroadcastOutcome.ControlHandled -> {
                    senderKeys.removeQuarantined(q.groupId, q.seq)
                    authState = loadSyncAuthState(item.group)
                    if (authState.hasConflict) break
                }
                is AtomicBroadcastOutcome.Duplicate -> {
                    senderKeys.removeQuarantined(q.groupId, q.seq)
                }
                is AtomicBroadcastOutcome.MissingKey,
                is AtomicBroadcastOutcome.Ignored -> Unit
            }
        }
        return recovered
    }

    /** Responds to a WebSocket `skdm_requested` wakeup by re-sending our SKDM to the requester. */
    suspend fun handleSkdmRequested(
        group: GroupSnapshot,
        requesterId: UUID,
        blockedPeers: Set<UUID> = emptySet(),
    ) {
        if (!group.isV2 || requesterId == account || requesterId in blockedPeers) return
        withContext(workDispatcher) { senderKeys.invalidateDistributedPeer(group.id, requesterId) }
        val refreshed = runCatching { syncRosterDelta(group) }.getOrDefault(group)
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
        nowMs: Long = System.currentTimeMillis(),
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
            runCatching {
                sendCompactControl(resolved, control, blockedPeers, approvedIds, nowMs)
            }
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

    private fun buildBroadcastPayload(
        group: GroupSnapshot,
        message: GroupMessage,
        approvedRevision: Int,
        nowMs: Long,
    ): GroupV2BroadcastPayload =
        GroupsV2BroadcastCodec.buildBroadcastPayload(
            account,
            core.device.id,
            store,
            group,
            message,
            approvedRevision,
            nowMs,
        )

    private fun resolveTitle(raw: GroupSnapshot, fallbackTitle: String): GroupSnapshot =
        GroupsV2BroadcastCodec.resolveTitle(raw, fallbackTitle, store)

    companion object {
        private const val MAX_SYNC_PAGES = 50
    }
}
