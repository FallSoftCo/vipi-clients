package co.fallsoft.vipi.groups

import co.fallsoft.vipi.app.LaunchFeedback
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.chat.PeerLearningContextStore
import co.fallsoft.vipi.chat.Wave6BChatHooks
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.MessageAttachments
import co.fallsoft.vipi.transport.ServiceFailure
import java.util.Base64
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

/*
 * GroupsV2Coordinator — Universal Groups v2 (250-500 members) broadcast send/sync, non-blocking
 * SKDM fanout, self-healing skdm-request, hash-chained compact controls, delta roster sync,
 * v1->v2 upgrade, push-level sync, and batch join-request approvals.
 *
 * Ownership: Coordinates GroupsV2Api, GroupsV2SenderKeys, GroupsMembership, and GroupsStore
 * while keeping legacy protocol_version == 1 pairwise groups 100% backwards-compatible.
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
                store.save(merged)
                merged
            }
            is GroupDetailDeltaResult.Full -> {
                detectDepartureAndMarkRotation(cached, delta.snapshot)
                val resolved = resolveTitle(delta.snapshot, cached.title)
                store.save(resolved)
                resolved
            }
        }
    }

    /** Ensures full member roster is cached locally before SKDM or admin operations. */
    suspend fun ensureFullRoster(group: GroupSnapshot): GroupSnapshot =
        if (!group.isCompactSummary && group.members.isNotEmpty()) group
        else syncRosterDelta(group.copy(isCompactSummary = true))

    internal fun detectDepartureAndMarkRotation(previous: GroupSnapshot?, next: GroupSnapshot) {
        if (!next.isV2 || next.isCompactSummary) return
        val nextIds = next.members.mapTo(HashSet()) { it.id }
        val prevIds =
            when {
                previous != null && !previous.isCompactSummary && previous.members.isNotEmpty() ->
                    previous.members.mapTo(HashSet()) { it.id }
                else -> membership.current(next.id)?.members?.mapTo(HashSet()) { it.id } ?: return
            }
        val removed = prevIds - nextIds
        if (removed.isNotEmpty()) {
            senderKeys.markRotationRequired(next.id, SenderKeyRotationReason.MEMBER_REMOVED.wire)
        }
    }

    /**
     * Best-effort, non-blocking SKDM distribution to every active roster member whose current
     * `device_id` has not yet received our active Sender Key.
     *
     * Batch-claims missing pairwise prekeys (`50`/batch) via `POST /v1/groups/{id}/keys/claim`
     * (supporting `last_resort_kem` fallback) and uploads pairwise SKDMs (`<= 100`/batch) via `POST
     * /v1/groups/{id}/skdm`. Never stalls the group if one peer is blocked or stale.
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
        val prepared =
            senderKeys.ensureLocalSenderKey(
                groupId = full.id,
                nowMs = nowMs,
                forceRotate = forceRotate,
                forceReason = forceReason,
            )
        val missing =
            senderKeys.missingDistributionTargets(
                groupId = full.id,
                rosterMembers = full.members,
                blockedPeers = blockedPeers,
                onlyTargets = onlyTargets,
            )
        if (missing.isEmpty()) {
            return SkdmDistributionSummary(prepared.rotated, 0, 0, 0, 0)
        }

        val largeGroupAutoAccept = full.largeRoomBehavior.isLargeGroup
        val needKeyClaim = missing.filter { member ->
            val targetDevice = member.device?.toString()
            !core.hasSession(member.id) ||
                store.vault.transaction {
                    store.vault
                        .get("peer-device", member.id.toString())
                        ?.toString(Charsets.UTF_8) != targetDevice
                }
        }

        var localFailures = 0
        for (chunk in needKeyClaim.chunked(GroupsV2Api.MAX_KEY_CLAIM_BATCH)) {
            val claims = chunk.map { it.id to UUID.randomUUID() }
            val claimed =
                try {
                    v2Api.claimGroupKeys(full.id, claims)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    localFailures += chunk.size
                    continue
                }
            val requestByUser = claims.toMap()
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
                    .onFailure { localFailures++ }
            }
            localFailures += claimed.skipped.size
        }

        val bootstrapZlib: ByteArray? =
            if (bootstrapTargets.isNotEmpty()) buildBootstrapZlib(full, prepared.meta.keyGeneration)
            else null

        val sealedPairs = ArrayList<Pair<GroupMember, JSONObject>>(missing.size)
        for (member in missing) {
            val deviceId = member.device ?: continue
            if (!core.hasSession(member.id)) {
                localFailures++
                continue
            }
            val sealed = runCatching {
                senderKeys.sealSkdmEnvelope(
                    groupId = full.id,
                    epoch = full.epoch,
                    recipientUserId = member.id,
                    recipientDeviceId = deviceId,
                    skdmBytes = prepared.skdmBytes,
                    bootstrapPacketZlib =
                        if (member.id in bootstrapTargets) bootstrapZlib else null,
                    nowMs = nowMs,
                )
            }
                .getOrNull()
            if (sealed != null) {
                sealedPairs += member to sealed
            } else {
                localFailures++
            }
        }

        var deliveredCount = 0
        var skippedBlockedCount = 0
        var skippedStaleCount = 0
        val deviceByMember = full.members.mapNotNull { m -> m.device?.let { m.id to it } }.toMap()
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
                    continue
                }
            val deliveredMap = LinkedHashMap<UUID, UUID>(result.delivered.size)
            for (uid in result.delivered) {
                val dev = deviceByMember[uid] ?: continue
                deliveredMap[uid] = dev
            }
            senderKeys.recordDelivered(full.id, deliveredMap)
            deliveredCount += result.delivered.size
            skippedBlockedCount += result.skippedBlocked.size
            skippedStaleCount += result.skippedStaleDevice.size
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
     * /v1/groups/{id}/broadcast`) for [message], handling optional media upload
     * (`GroupMediaGrant`), non-blocking SKDM distribution, and up to 10 mention wakeups.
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

        val approvedRevision =
            membership.current(current.id)?.revision ?: message.membershipRevision
        val payload =
            buildBroadcastPayload(
                group = current,
                message = message,
                approvedRevision = approvedRevision,
                nowMs = nowMs,
            )
        val ciphertext = senderKeys.encryptBroadcast(current.id, GroupsStore.bytes(payload), nowMs)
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
        store.vault.transaction {
            if (!message.features.isNonTimelineEvent) {
                LaunchFeedback.groupAccepted(store.vault, message.id.toString(), message.createdAt)
            }
            store.saveMessageInTransaction(
                message.copy(delivery = GroupDelivery.ACCEPTED, broadcastSeq = receipt.seq)
            )
            senderKeys.saveBroadcastCursorInTransaction(current.id, receipt.seq)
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
            senderKeys.markRotationRequired(group.id, SenderKeyRotationReason.MEMBER_REMOVED.wire)
        }
        distributeMissingSkdms(
            group = group,
            blockedPeers = blockedPeers,
            bootstrapTargets = newJoinersForBootstrap,
            forceRotate = mustRotate,
            forceReason = if (mustRotate) SenderKeyRotationReason.MEMBER_REMOVED.wire else null,
            nowMs = nowMs,
        )
        val clear = control.toCanonicalJson().toByteArray(Charsets.UTF_8)
        val ciphertext = senderKeys.encryptBroadcast(group.id, clear, nowMs)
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
     * Pulls ordered v2 broadcast ciphertexts above the local cursor, decrypts each via
     * `GroupCipher`, applies verified `CompactGroupControl` hash chains, quarantines missing-key
     * messages + invokes `POST /v1/groups/{id}/skdm-request`, and ACKs the advanced cursor.
     */
    suspend fun syncGroupBroadcasts(
        group: GroupSnapshot,
        blockedPeers: Set<UUID> = emptySet(),
        nowMs: Long = System.currentTimeMillis(),
        onCommitted: (GroupMessage) -> Unit = {},
    ): List<GroupMessage> {
        if (!group.isV2) return emptyList()
        var current = group
        var cursor = maxOf(senderKeys.broadcastCursor(current.id), current.lastAckedSeq)
        val newlyReceived = mutableListOf<GroupMessage>()
        val missingKeySenders = LinkedHashSet<UUID>()

        for (pageIndex in 0 until MAX_SYNC_PAGES) {
            val page =
                v2Api.fetchBroadcast(
                    current.id,
                    afterSeq = cursor,
                    limit = GroupsV2Api.DEFAULT_BROADCAST_PAGE_LIMIT,
                )
            for (item in page.messages) {
                cursor = maxOf(cursor, item.seq)
                if (item.senderId == account || item.senderId in blockedPeers) continue
                if (item.epoch > current.epoch) {
                    runCatching { syncRosterDelta(current) }.onSuccess { current = it }
                }
                val delivered =
                    processBroadcastItem(
                        group = current,
                        item = item,
                        nowMs = nowMs,
                        missingKeySenders = missingKeySenders,
                    )
                if (delivered != null) {
                    newlyReceived += delivered
                    if (!delivered.features.isNonTimelineEvent) {
                        onCommitted(delivered)
                    }
                }
            }
            if (!page.hasMore || page.messages.isEmpty()) break
        }

        if (cursor > senderKeys.broadcastCursor(current.id)) {
            senderKeys.saveBroadcastCursor(current.id, cursor)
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

    private fun processBroadcastItem(
        group: GroupSnapshot,
        item: BroadcastItem,
        nowMs: Long,
        missingKeySenders: MutableSet<UUID>,
    ): GroupMessage? {
        val ciphertext = runCatching { item.ciphertextBytes() }.getOrNull() ?: return null
        val approved = membership.current(group.id)
        val senderAuthorized =
            if (approved != null) approved.contains(item.senderId)
            else group.members.any { it.id == item.senderId }
        if (!senderAuthorized) return null

        return when (
            val result = senderKeys.decryptBroadcast(group.id, item.senderId, ciphertext)
        ) {
            is BroadcastDecryptResult.Decrypted -> {
                handleDecryptedBroadcast(group, item, result.plaintext, nowMs)
            }
            is BroadcastDecryptResult.MissingSenderKey -> {
                senderKeys.quarantineBroadcast(
                    QuarantinedBroadcast(
                        groupId = group.id,
                        seq = item.seq,
                        messageId = item.messageId,
                        senderId = item.senderId,
                        senderDeviceId = item.senderDeviceId,
                        epoch = item.epoch,
                        kind = item.kind,
                        cipherType = item.cipherType,
                        ciphertextB64 = item.ciphertextB64,
                        attachmentIds = item.attachmentIds,
                        silent = item.silent,
                        createdAtMs = item.createdAtMs,
                        quarantinedAtMs = nowMs,
                    )
                )
                missingKeySenders += result.senderId
                null
            }
            is BroadcastDecryptResult.Duplicate,
            is BroadcastDecryptResult.Invalid -> null
        }
    }

    private fun handleDecryptedBroadcast(
        group: GroupSnapshot,
        item: BroadcastItem,
        plaintext: ByteArray,
        nowMs: Long,
    ): GroupMessage? {
        if (item.kind == "control") {
            val rawJson = plaintext.toString(Charsets.UTF_8)
            val obj = CollabJsonValue.parse(rawJson) as? CollabJsonValue.Obj ?: return null
            val control =
                runCatching { CompactGroupControl.fromJsonObject(obj) }.getOrNull() ?: return null
            store.vault.transaction {
                runCatching {
                    membership.applyCompactControlInTransaction(
                        control = control,
                        group = group.id,
                        currentEpoch = group.epoch,
                        authenticatedSender = item.senderId,
                        maxMembers = group.maxMembers,
                    )
                }
                if (control.action == CompactGroupControlAction.REMOVE || control.rotateSenderKey) {
                    senderKeys.markRotationRequiredInTransaction(
                        group.id,
                        SenderKeyRotationReason.MEMBER_REMOVED.wire,
                    )
                }
            }
            return null
        }

        val payload = runCatching { GroupsStore.json(plaintext) }.getOrNull() ?: return null
        if (
            payload.optString("group_id").lowercase(Locale.ROOT) !=
                group.id.toString().lowercase(Locale.ROOT)
        ) {
            return null
        }
        val text = payload.optString("text", "")
        val attachments =
            if (payload.has("attachments") && !payload.isNull("attachments")) {
                runCatching { MessageAttachments.parse(payload) }.getOrDefault(emptyList())
            } else emptyList()
        if (text.isBlank() && attachments.isEmpty()) return null
        val revision =
            payload
                .optInt("group_revision", membership.current(group.id)?.revision ?: 1)
                .coerceAtLeast(1)
        val features = ChatFeatures.parse(payload, text)
        val saved =
            GroupMessage(
                id = item.messageId,
                group = group.id,
                epoch = item.epoch,
                membershipRevision = revision,
                sender = item.senderId,
                text = text,
                createdAt = item.createdAtMs,
                delivery = GroupDelivery.RECEIVED,
                features = features,
                actionDevice = item.senderDeviceId.takeIf { features.reaction != null },
                silent = item.silent,
                attachments = attachments,
                broadcastSeq = item.seq,
            )
        store.vault.transaction {
            if (store.messageInTransaction(group.id, saved.id) == null) {
                store.saveMessageInTransaction(saved)
                payload.opt("learning_context")?.let { rawCtx ->
                    PeerLearningContextStore.receivePeerInTransaction(
                        vault = store.vault,
                        ref = ConversationRef.Group(group.id),
                        peer = item.senderId,
                        raw = rawCtx,
                    )
                }
                Wave6BChatHooks.onGroupReceiveInTransaction(
                    vault = store.vault,
                    groupId = group.id,
                    sender = item.senderId,
                    payload = payload,
                    features = features,
                    nowMs = nowMs,
                )
            }
        }
        return saved
    }

    /**
     * Receives an incoming pairwise `group_kind == "skdm"` envelope, installs the sender's Sender
     * Key, applies any attached [BootstrapRosterPacket], and replays quarantined broadcasts from
     * that sender!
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

        opened.bootstrapPacket?.let { packet ->
            store.vault.transaction { membership.bootstrapFromPacketInTransaction(packet) }
        }

        val activeGroup =
            group ?: store.snapshots().firstOrNull { it.id == item.group } ?: return emptyList()
        val quarantined = senderKeys.quarantinedForSender(item.group, opened.senderId)
        val recovered = mutableListOf<GroupMessage>()
        for (q in quarantined) {
            val rawBytes =
                runCatching { Base64.getDecoder().decode(q.ciphertextB64) }.getOrNull() ?: continue
            when (val res = senderKeys.decryptBroadcast(q.groupId, q.senderId, rawBytes)) {
                is BroadcastDecryptResult.Decrypted -> {
                    val broadcastItem =
                        BroadcastItem(
                            seq = q.seq,
                            messageId = q.messageId,
                            senderId = q.senderId,
                            senderDeviceId = q.senderDeviceId,
                            epoch = q.epoch,
                            kind = q.kind,
                            cipherType = q.cipherType,
                            ciphertextB64 = q.ciphertextB64,
                            attachmentIds = q.attachmentIds,
                            silent = q.silent,
                            createdAtMs = q.createdAtMs,
                            expiresAt = "",
                        )
                    handleDecryptedBroadcast(activeGroup, broadcastItem, res.plaintext, nowMs)
                        ?.let {
                            recovered += it
                            if (!it.features.isNonTimelineEvent) onCommitted(it)
                        }
                    senderKeys.removeQuarantined(q.groupId, q.seq)
                }
                is BroadcastDecryptResult.Duplicate -> {
                    senderKeys.removeQuarantined(q.groupId, q.seq)
                }
                is BroadcastDecryptResult.MissingSenderKey,
                is BroadcastDecryptResult.Invalid -> Unit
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
        senderKeys.invalidateDistributedPeer(group.id, requesterId)
        val refreshed = runCatching { syncRosterDelta(group) }.getOrDefault(group)
        distributeMissingSkdms(
            group = refreshed,
            blockedPeers = blockedPeers,
            onlyTargets = setOf(requesterId),
            bootstrapTargets = setOf(requesterId),
        )
    }

    /**
     * Evaluates one-way `1 -> 2` protocol negotiation and triggers `POST
     * /v1/groups/{id}/upgrade-v2` when all active devices support v2. Returns upgraded snapshot or
     * null if still v1.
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
            val resolved = resolveTitle(upgraded, group.title)
            store.save(resolved)
            resolved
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
        store.preferences(group.id) { it.copy(muted = persisted == GroupPushLevel.MUTED) }
        val updated = group.copy(pushLevel = persisted)
        store.save(updated)
        return updated
    }

    /**
     * Batch-approves up to 50 pending invite-link join requests in 1 atomic epoch bump, then
     * broadcasts 1 compact `ADD` control + sends `SKDM` + `BootstrapRosterPacket` to the joiners.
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
        val resolved = resolveTitle(updated, full.title)
        store.save(resolved)

        val currentApproved = membership.current(full.id)
        if (resolved.isV2 && currentApproved != null && approvedIds.isNotEmpty()) {
            val newMembers =
                approvedIds
                    .filter { !currentApproved.contains(it) }
                    .map {
                        GroupsV2Member(it.toString().lowercase(Locale.ROOT), GroupsV2Role.MEMBER)
                    }
            if (newMembers.isNotEmpty()) {
                val prevV2 = currentApproved.toV2Roster(full.epoch, resolved.maxMembers)
                val nextMembers = (prevV2.members + newMembers).sortedBy { it.canonicalUserId }
                val nextRev = prevV2.revision + 1
                val titleKeyB64 =
                    GroupTitleCrypto.loadRecord(full.id, store.vault)?.key?.let {
                        Base64.getEncoder().encodeToString(it)
                    }
                val control =
                    CompactGroupControl(
                        groupId = full.id.toString().lowercase(Locale.ROOT),
                        action = CompactGroupControlAction.ADD,
                        epoch = resolved.epoch,
                        fromRevision = prevV2.revision,
                        toRevision = nextRev,
                        prevRosterHash = GroupsV2RosterHash.compute(prevV2),
                        nextRosterHash =
                            GroupsV2RosterHash.compute(
                                full.id.toString().lowercase(Locale.ROOT),
                                resolved.epoch,
                                nextRev,
                                nextMembers,
                            ),
                        delta = CompactGroupControlDelta(added = newMembers),
                        actorId = account.toString().lowercase(Locale.ROOT),
                        titleKeyB64 = titleKeyB64,
                        rotateSenderKey = false,
                    )
                store.vault.transaction {
                    membership.applyCompactControlInTransaction(
                        control = control,
                        group = full.id,
                        currentEpoch = full.epoch,
                        authenticatedSender = account,
                        maxMembers = resolved.maxMembers,
                    )
                }
                runCatching {
                    sendCompactControl(
                        group = resolved,
                        control = control,
                        blockedPeers = blockedPeers,
                        newJoinersForBootstrap = approvedIds,
                        nowMs = nowMs,
                    )
                }
            }
        }
        return resolved
    }

    suspend fun declineJoinRequest(group: GroupSnapshot, joinRequestId: UUID): GroupSnapshot {
        val nextEpoch =
            v2Api.declineJoinRequest(
                groupId = group.id,
                joinRequestId = joinRequestId,
                requestId = UUID.randomUUID(),
                expectedEpoch = group.epoch,
            )
        val updated =
            group.copy(
                epoch = maxOf(group.epoch, nextEpoch),
                joinRequests = group.joinRequests.filter { it.id != joinRequestId },
            )
        store.save(updated)
        return updated
    }

    private fun buildBootstrapZlib(group: GroupSnapshot, keyGeneration: Int): ByteArray? =
        GroupsV2BroadcastCodec.buildBootstrapZlib(group, membership, store, keyGeneration)

    private fun buildBroadcastPayload(
        group: GroupSnapshot,
        message: GroupMessage,
        approvedRevision: Int,
        nowMs: Long,
    ): JSONObject =
        GroupsV2BroadcastCodec.buildBroadcastPayload(
            account = account,
            deviceId = core.device.id,
            store = store,
            group = group,
            message = message,
            approvedRevision = approvedRevision,
            nowMs = nowMs,
        )

    private fun resolveTitle(raw: GroupSnapshot, fallbackTitle: String): GroupSnapshot =
        GroupsV2BroadcastCodec.resolveTitle(raw, fallbackTitle, store)

    companion object {
        private const val MAX_SYNC_PAGES = 50
    }
}
