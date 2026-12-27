package co.fallsoft.vipi.groups

import android.util.Log
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.chat.CollabWireObject
import co.fallsoft.vipi.chat.EtiquetteHoldStore
import co.fallsoft.vipi.chat.PaymentRequestPayload
import co.fallsoft.vipi.chat.PeerPaymentProfile
import co.fallsoft.vipi.chat.Wave6BChatHooks
import co.fallsoft.vipi.etiquette.EtiquettePayload
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.MessageAttachments
import co.fallsoft.vipi.notifications.CustomSoundStore
import co.fallsoft.vipi.transport.ServerClock
import java.util.Base64
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONObject

internal data class DecodedBroadcastMessage(
    val message: GroupMessage,
    val featurePayload: JSONObject,
)

internal data class BroadcastSyncAuthState(
    val approved: GroupApprovedRoster?,
    val approvedIds: Set<UUID>,
    val hasConflict: Boolean,
)

internal sealed class AtomicBroadcastOutcome {
    data class CommittedMessage(val message: GroupMessage) : AtomicBroadcastOutcome()

    data object ControlHandled : AtomicBroadcastOutcome()

    data class MissingKey(val senderId: UUID) : AtomicBroadcastOutcome()

    data object Duplicate : AtomicBroadcastOutcome()

    data object Ignored : AtomicBroadcastOutcome()
}

private class BroadcastBindingRollbackException(message: String, cause: Throwable? = null) :
    RuntimeException(message, cause)

private class ControlQuarantineRollbackException(val requiresRotation: Boolean) :
    RuntimeException("Out-of-order compact control quarantined")

internal data class SkdmPeerSkipState(
    val deviceId: UUID,
    val reason: String,
    val attempts: Int,
    val nextRetryAtMs: Long,
) {
    val isBlocked: Boolean
        get() = reason == REASON_BLOCKED || nextRetryAtMs == Long.MAX_VALUE

    fun shouldSkip(currentDeviceId: UUID, nowMs: Long): Boolean =
        deviceId == currentDeviceId && (isBlocked || nowMs < nextRetryAtMs)

    fun json(): JSONObject =
        JSONObject()
            .put("device_id", deviceId.toString().lowercase(Locale.ROOT))
            .put("reason", reason)
            .put("attempts", attempts)
            .put("next_retry_at_ms", nextRetryAtMs)

    companion object {
        const val REASON_BLOCKED = "blocked"
        const val REASON_STALE_DEVICE = "stale_device"
        const val REASON_QUEUE_FULL = "queue_full"
        const val REASON_LOCAL_ERROR = "local_error"
        const val REASON_IDENTITY_CHANGED = "identity_changed"
        const val BASE_BACKOFF_MS = 60_000L
        const val MAX_BACKOFF_MS = 3_600_000L

        fun backoffMsForAttempt(attempt: Int): Long {
            val shift = (attempt.coerceAtLeast(1) - 1).coerceAtMost(10)
            return minOf(MAX_BACKOFF_MS, BASE_BACKOFF_MS shl shift)
        }

        fun nextState(
            previous: SkdmPeerSkipState?,
            deviceId: UUID,
            reason: String,
            blocked: Boolean,
            nowMs: Long,
        ): SkdmPeerSkipState {
            val prevAttempts = if (previous?.deviceId == deviceId) previous.attempts else 0
            val attempts = (prevAttempts + 1).coerceAtMost(1_000)
            val nextRetry =
                if (blocked || reason == REASON_BLOCKED) Long.MAX_VALUE
                else nowMs + backoffMsForAttempt(attempts)
            return SkdmPeerSkipState(
                deviceId = deviceId,
                reason = if (blocked) REASON_BLOCKED else reason,
                attempts = attempts,
                nextRetryAtMs = nextRetry,
            )
        }

        fun parse(o: JSONObject): SkdmPeerSkipState =
            SkdmPeerSkipState(
                deviceId = UUID.fromString(o.getString("device_id")),
                reason = o.optNonNullString("reason") ?: REASON_LOCAL_ERROR,
                attempts = o.optInt("attempts", 1).coerceAtLeast(1),
                nextRetryAtMs = o.optLong("next_retry_at_ms", 0L),
            )
    }
}

internal object GroupsV2BroadcastCodec {
    const val MAX_CLOCK_SKEW_MS = 300_000L
    const val MAX_BROADCAST_TTL_MS =
        GroupsV2Policy.SERVER_CIPHERTEXT_TTL_DAYS * 86_400_000L + MAX_CLOCK_SKEW_MS

    fun buildBootstrapZlib(
        group: GroupSnapshot,
        membership: GroupsMembership,
        store: GroupsStore,
        keyGeneration: Int,
    ): ByteArray? {
        val (approved, approvedEpoch, titleKeyB64) =
            store.vault.transaction {
                val roster = membership.currentInTransaction(group.id) ?: return@transaction null
                val epoch = membership.storedEpochInTransaction(group.id) ?: return@transaction null
                val keyB64 =
                    GroupTitleCrypto.loadRecordInTransaction(group.id, store.vault)?.key?.let {
                        Base64.getEncoder().encodeToString(it)
                    }
                Triple(roster, epoch, keyB64)
            } ?: return null
        if (!approved.matches(group) || approvedEpoch < 1) return null
        val v2Roster = approved.toV2Roster(group.epoch, group.maxMembers)
        return BootstrapRosterPacket(
                groupId = v2Roster.canonicalGroupId,
                epoch = group.epoch,
                revision = v2Roster.revision,
                keyGeneration = keyGeneration,
                maxMembers = group.maxMembers,
                rosterHash = GroupsV2RosterHash.compute(v2Roster),
                members = v2Roster.members,
                titleKeyB64 = titleKeyB64,
            )
            .encodeZlib()
    }

    /**
     * Builds the canonical `:core` [GroupV2BroadcastPayload] (`"kind": "group-v2-message"`)
     * matching iOS byte-for-byte.
     */
    fun buildBroadcastPayload(
        account: UUID,
        deviceId: UUID,
        store: GroupsStore,
        group: GroupSnapshot,
        message: GroupMessage,
        approvedRevision: Int,
        nowMs: Long,
    ): GroupV2BroadcastPayload =
        store.vault.transaction {
            buildBroadcastPayloadInTransaction(
                account = account,
                deviceId = deviceId,
                store = store,
                group = group,
                message = message,
                approvedRevision = approvedRevision,
                nowMs = nowMs,
            )
        }

    fun buildBroadcastPayloadInTransaction(
        account: UUID,
        deviceId: UUID,
        store: GroupsStore,
        group: GroupSnapshot,
        message: GroupMessage,
        approvedRevision: Int,
        nowMs: Long,
    ): GroupV2BroadcastPayload {
        val featuresWire = JSONObject()
        message.features.writeWire(featuresWire)
        val behavior = group.largeRoomBehavior
        if (!message.features.isNonTimelineEvent && behavior.broadcastPaymentProfile) {
            Wave6BChatHooks.onGroupPreparePayloadInTransaction(
                vault = store.vault,
                payload = featuresWire,
                groupId = group.id,
                peer = group.id,
                peerDevice = "group-broadcast",
                messageId = message.id,
                features = message.features,
                nowMs = nowMs,
            )
        }
        val boundedAttachments =
            message.attachments.take(GroupsV2Policy.MAX_ATTACHMENTS_PER_MESSAGE)
        val attachmentJson =
            when {
                boundedAttachments.isEmpty() -> null
                boundedAttachments.size == 1 -> {
                    MessageAttachments.validate(boundedAttachments)
                    boundedAttachments.single().json().toString()
                }
                else -> MessageAttachments.json(boundedAttachments).toString()
            }
        return GroupV2BroadcastPayload(
            messageId = message.id.toString().lowercase(Locale.ROOT),
            groupId = group.id.toString().lowercase(Locale.ROOT),
            senderId = account.toString().lowercase(Locale.ROOT),
            senderDeviceId = deviceId.toString().lowercase(Locale.ROOT),
            epoch = group.epoch,
            membershipRevision = approvedRevision.coerceAtLeast(1),
            createdAtMs = message.createdAt,
            text = message.text,
            attachmentJson = attachmentJson,
            chatFeaturesJson = featuresWire.optJSONObject("chat_features")?.toString(),
            collabObjJson = featuresWire.optJSONObject(CollabWireObject.FIELD_NAME)?.toString(),
            paymentProfileJson =
                featuresWire.optJSONObject(PeerPaymentProfile.FIELD_NAME)?.toString(),
            paymentRequestJson =
                featuresWire.optJSONObject(PaymentRequestPayload.FIELD_NAME)?.toString(),
            callMeJson = null,
            etiquetteJson = featuresWire.optJSONObject(EtiquettePayload.FIELD_NAME)?.toString(),
            notificationSoundJson =
                if (!message.features.isNonTimelineEvent) {
                    CustomSoundStore.groupBroadcastDescriptorJsonInTransaction(
                        store.vault,
                        group.id,
                    )
                } else null,
        )
    }

    /**
     * Decodes a decrypted `:core` [GroupV2BroadcastPayload] and strictly asserts every inner field
     * matches the outer relay [BroadcastItem] & [group] metadata plus timestamp sanity bounds.
     *
     * Throws on ANY mismatch so the caller's atomic `vault.transaction` rolls back Sender Key
     * ratchet state cleanly.
     */
    fun decodeAndVerifyBroadcast(
        group: GroupSnapshot,
        item: BroadcastItem,
        plaintext: ByteArray,
        nowMs: Long,
    ): DecodedBroadcastMessage {
        val wire = GroupV2BroadcastPayload.decode(plaintext)
        val innerGroupId = UUID.fromString(wire.groupId)
        val innerSenderId = UUID.fromString(wire.senderId)
        val innerSenderDeviceId = UUID.fromString(wire.senderDeviceId)
        val innerMessageId = UUID.fromString(wire.messageId)
        require(innerGroupId == group.id) {
            "Inner broadcast group_id $innerGroupId != ${group.id}"
        }
        require(innerSenderId == item.senderId) {
            "Inner broadcast sender_id $innerSenderId != ${item.senderId}"
        }
        require(innerSenderDeviceId == item.senderDeviceId) {
            "Inner broadcast sender_device_id $innerSenderDeviceId != ${item.senderDeviceId}"
        }
        require(innerMessageId == item.messageId) {
            "Inner broadcast message_id $innerMessageId != ${item.messageId}"
        }
        require(wire.epoch == item.epoch) { "Inner broadcast epoch ${wire.epoch} != ${item.epoch}" }
        require(wire.createdAtMs > 0L) { "Inner broadcast created_at_ms must be > 0" }
        require(wire.createdAtMs <= nowMs + MAX_CLOCK_SKEW_MS) {
            "Inner broadcast created_at_ms is too far in the future"
        }
        require(nowMs <= wire.createdAtMs + MAX_BROADCAST_TTL_MS) {
            "Inner broadcast created_at_ms is older than retention TTL"
        }
        require(abs(wire.createdAtMs - item.createdAtMs) <= MAX_CLOCK_SKEW_MS) {
            "Inner broadcast created_at_ms diverges from envelope timestamp"
        }

        val attachments = parseCanonicalAttachments(wire.attachmentJson)
        val featurePayload =
            JSONObject().put("created_at_ms", wire.createdAtMs).put("silent", item.silent)
        wire.chatFeaturesJson?.let { featurePayload.put("chat_features", JSONObject(it)) }
        wire.collabObjJson?.let { featurePayload.put(CollabWireObject.FIELD_NAME, JSONObject(it)) }
        wire.paymentProfileJson?.let {
            featurePayload.put(PeerPaymentProfile.FIELD_NAME, JSONObject(it))
        }
        wire.paymentRequestJson?.let {
            featurePayload.put(PaymentRequestPayload.FIELD_NAME, JSONObject(it))
        }
        wire.etiquetteJson?.let {
            featurePayload.put(EtiquettePayload.FIELD_NAME, JSONObject(it))
        }
        wire.notificationSoundJson?.let {
            featurePayload.put(CustomSoundStore.WIRE_FIELD_NAME, JSONObject(it))
        }
        // Call-Me pings are strictly 1:1 DM signals; ignore call_me in group broadcasts.
        val features =
            GroupsCrypto.parseIncomingGroupFeatures(
                featurePayload,
                wire.text,
                item.senderId,
                transportSilent = item.silent,
            )
        val hasRenderableText =
            wire.text.codePoints().anyMatch { cp ->
                cp != 0x0085 &&
                    cp != 0x00A0 &&
                    cp !in 0x001C..0x001F &&
                    !Character.isWhitespace(cp) &&
                    !Character.isSpaceChar(cp)
            }
        require(
            hasRenderableText ||
                attachments.isNotEmpty() ||
                features.copy(etiquette = null) != ChatFeatures.EMPTY
        ) {
            "Broadcast message has no renderable content"
        }

        val initialSilent =
            if (features.etiquette != null) {
                features.etiquette.mode == co.fallsoft.vipi.etiquette.EtiquetteMode.SILENT
            } else {
                item.silent
            }
        val saved =
            GroupMessage(
                id = item.messageId,
                group = group.id,
                epoch = item.epoch,
                membershipRevision = wire.membershipRevision,
                sender = item.senderId,
                text = wire.text,
                createdAt = wire.createdAtMs,
                delivery = GroupDelivery.RECEIVED,
                features = features,
                actionDevice = item.senderDeviceId.takeIf { features.reaction != null },
                silent = initialSilent,
                attachments = attachments,
                broadcastSeq = item.seq,
            )
        return DecodedBroadcastMessage(message = saved, featurePayload = featurePayload)
    }

    internal fun parseCanonicalAttachments(attachmentJson: String?): List<AttachmentManifest> {
        val raw = attachmentJson?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyList()
        return when (raw[0]) {
            '{' ->
                listOf(AttachmentManifest.parse(JSONObject(raw))).also(MessageAttachments::validate)
            '[' -> MessageAttachments.parse(JSONObject().put("attachments", JSONArray(raw)))
            else -> throw IllegalArgumentException("Invalid canonical attachment JSON")
        }
    }

    fun resolveTitle(raw: GroupSnapshot, fallbackTitle: String, store: GroupsStore): GroupSnapshot {
        val resolved = GroupTitleCrypto.resolve(raw, store.vault)
        return if (resolved.title.isEmpty()) {
            resolved.copy(title = fallbackTitle.ifEmpty { "Encrypted group" })
        } else resolved
    }

    fun buildAndApplyJoinApproveControl(
        account: UUID,
        store: GroupsStore,
        membership: GroupsMembership,
        full: GroupSnapshot,
        resolved: GroupSnapshot,
        approvedIds: Set<UUID>,
    ): CompactGroupControl? {
        val currentApproved = membership.current(full.id) ?: return null
        if (!resolved.isV2 || approvedIds.isEmpty()) return null
        val newMembers =
            approvedIds
                .filter { !currentApproved.contains(it) }
                .map { GroupsV2Member(it.toString().lowercase(Locale.ROOT), GroupsV2Role.MEMBER) }
        if (newMembers.isEmpty()) return null
        val prevV2 = currentApproved.toV2Roster(full.epoch, resolved.maxMembers)
        val nextMembers = (prevV2.members + newMembers).sortedBy { it.canonicalUserId }
        val nextRev = prevV2.revision + 1
        val titleKeyB64 =
            GroupTitleCrypto.loadRecord(full.id, store.vault)?.key?.let {
                Base64.getEncoder().encodeToString(it)
            }
        val ctrl =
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
                control = ctrl,
                group = full.id,
                currentEpoch = full.epoch,
                authenticatedSender = account,
                maxMembers = resolved.maxMembers,
            )
            for (uid in approvedIds) {
                GroupsV2SenderKeys.clearPeerKeyMetadataInTransaction(store.vault, full.id, uid)
            }
            val skMetaRaw =
                store.vault.get(
                    GroupsV2SenderKeys.KIND_SK_META,
                    full.id.toString().lowercase(Locale.ROOT),
                )
            val existingMeta =
                skMetaRaw?.let { raw ->
                    GroupsV2SenderKeys.parseStoredRecord("sk_meta_join_approve") {
                        GroupSenderKeyMeta.parse(GroupsStore.json(raw))
                    }
                } ?: GroupSenderKeyMeta(groupId = full.id)
            val newBootstrapPeers = approvedIds.filter { it != account }.toSet()
            if (newBootstrapPeers.isNotEmpty()) {
                store.vault.put(
                    GroupsV2SenderKeys.KIND_SK_META,
                    full.id.toString().lowercase(Locale.ROOT),
                    GroupsStore.bytes(
                        existingMeta
                            .copy(
                                pendingBootstrapPeers =
                                    existingMeta.pendingBootstrapPeers + newBootstrapPeers,
                                distributedToDevices =
                                    existingMeta.distributedToDevices - newBootstrapPeers,
                            )
                            .json()
                    ),
                )
            }
            enqueuePendingV2ControlInTransaction(
                vault = store.vault,
                groupId = full.id,
                control = ctrl,
                bootstrapTargets = approvedIds,
                nowMs = ServerClock.shared.effectiveServerNowMs(),
            )
        }
        return ctrl
    }

    fun toQuarantined(groupId: UUID, item: BroadcastItem, nowMs: Long) =
        QuarantinedBroadcast(
            groupId = groupId,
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

    fun toBroadcastItem(q: QuarantinedBroadcast) =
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

    fun detectDepartureAndMarkRotation(
        membership: GroupsMembership,
        senderKeys: GroupsV2SenderKeys,
        previous: GroupSnapshot?,
        next: GroupSnapshot,
    ) {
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

    fun replayQuarantinedItems(
        account: UUID,
        store: GroupsStore,
        membership: GroupsMembership,
        senderKeys: GroupsV2SenderKeys,
        activeGroup: GroupSnapshot,
        initialAuthState: BroadcastSyncAuthState,
        onlySenderId: UUID?,
        nowMs: Long,
    ): Pair<List<GroupMessage>, BroadcastSyncAuthState> {
        var authState = initialAuthState
        if (
            authState.hasConflict || authState.approved == null || account !in authState.approvedIds
        ) {
            return emptyList<GroupMessage>() to authState
        }
        val recovered = mutableListOf<GroupMessage>()
        var senderFilter = onlySenderId
        repeat(4) {
            val activeFilter = senderFilter
            val quarantined =
                if (activeFilter == null) senderKeys.allQuarantined(activeGroup.id)
                else senderKeys.quarantinedForSender(activeGroup.id, activeFilter)
            var controlProgressed = false
            for (q in quarantined) {
                val blocked =
                    store.vault.transaction {
                        val isBlocked = store.vault.get("blocked", q.senderId.toString()) != null
                        if (isBlocked) {
                            senderKeys.removeQuarantinedInTransaction(q.groupId, q.seq)
                        }
                        isBlocked
                    }
                if (blocked) continue
                if (q.senderId !in authState.approvedIds) continue
                val broadcastItem = toBroadcastItem(q)
                when (
                    val outcome =
                        processIncomingBroadcast(
                            account = account,
                            store = store,
                            membership = membership,
                            senderKeys = senderKeys,
                            group = activeGroup,
                            item = broadcastItem,
                            authState = authState,
                            nowMs = nowMs,
                        )
                ) {
                    is AtomicBroadcastOutcome.CommittedMessage -> {
                        recovered += outcome.message
                        senderKeys.removeQuarantined(q.groupId, q.seq)
                    }
                    is AtomicBroadcastOutcome.ControlHandled -> {
                        senderKeys.removeQuarantined(q.groupId, q.seq)
                        authState = loadSyncAuthState(store, membership, activeGroup.id)
                        controlProgressed = true
                        senderFilter = null
                        if (authState.hasConflict) return recovered to authState
                    }
                    is AtomicBroadcastOutcome.Duplicate -> {
                        senderKeys.removeQuarantined(q.groupId, q.seq)
                    }
                    is AtomicBroadcastOutcome.MissingKey,
                    is AtomicBroadcastOutcome.Ignored -> Unit
                }
            }
            if (!controlProgressed) return recovered to authState
        }
        return recovered to authState
    }

    fun loadSyncAuthState(store: GroupsStore, membership: GroupsMembership, groupId: UUID) =
        store.vault.transaction {
            val approved = membership.currentInTransaction(groupId)
            val ids =
                approved?.members?.mapTo(HashSet(approved.members.size)) { it.id } ?: emptySet()
            val conflict = store.vault.get("group-membership-conflict", groupId.toString()) != null
            BroadcastSyncAuthState(approved = approved, approvedIds = ids, hasConflict = conflict)
        }

    /**
     * Atomically decrypts, verifies inner bindings, and applies one incoming Groups v2 broadcast
     * (message or compact control) inside ONE `vault.transaction`. Any binding mismatch or
     * out-of-order control rolls back the Sender Key ratchet cleanly.
     */
    fun processIncomingBroadcast(
        account: UUID,
        store: GroupsStore,
        membership: GroupsMembership,
        senderKeys: GroupsV2SenderKeys,
        group: GroupSnapshot,
        item: BroadcastItem,
        authState: BroadcastSyncAuthState,
        nowMs: Long,
    ): AtomicBroadcastOutcome {
        val ciphertext =
            runCatching { item.ciphertextBytes() }.getOrNull()
                ?: run {
                    senderKeys.removeQuarantined(group.id, item.seq)
                    logBroadcast("invalid_ciphertext", group.id, item.seq, item.kind)
                    return AtomicBroadcastOutcome.Ignored
                }
        val senderBlocked =
            store.vault.transaction {
                val blocked = store.vault.get("blocked", item.senderId.toString()) != null
                if (blocked) {
                    senderKeys.removeQuarantinedInTransaction(group.id, item.seq)
                }
                blocked
            }
        if (senderBlocked) {
            logBroadcast("sender_blocked", group.id, item.seq, item.kind)
            return AtomicBroadcastOutcome.Ignored
        }
        if (authState.hasConflict) {
            senderKeys.quarantineBroadcast(toQuarantined(group.id, item, nowMs))
            logBroadcast("membership_conflict", group.id, item.seq, item.kind)
            return AtomicBroadcastOutcome.Ignored
        }
        if (authState.approved == null) {
            // Fail closed: NEVER trust raw server `group.members` when unbootstrapped!
            senderKeys.quarantineBroadcast(toQuarantined(group.id, item, nowMs))
            logBroadcast("missing_approved", group.id, item.seq, item.kind)
            return AtomicBroadcastOutcome.MissingKey(item.senderId)
        }
        if (account !in authState.approvedIds) {
            logBroadcast("account_not_approved", group.id, item.seq, item.kind)
            return AtomicBroadcastOutcome.Ignored
        }
        if (item.senderId !in authState.approvedIds) {
            senderKeys.quarantineBroadcast(toQuarantined(group.id, item, nowMs))
            logBroadcast("sender_not_approved", group.id, item.seq, item.kind)
            return AtomicBroadcastOutcome.Ignored
        }

        return try {
            store.vault.transaction {
                if (store.vault.get("blocked", item.senderId.toString()) != null) {
                    senderKeys.removeQuarantinedInTransaction(group.id, item.seq)
                    logBroadcast("sender_blocked_in_tx", group.id, item.seq, item.kind)
                    return@transaction AtomicBroadcastOutcome.Ignored
                }
                when (
                    val result =
                        senderKeys.decryptBroadcastInTransaction(
                            group.id,
                            item.senderId,
                            ciphertext,
                        )
                ) {
                    is BroadcastDecryptResult.Decrypted ->
                        applyDecryptedInTransaction(
                                store = store,
                                membership = membership,
                                senderKeys = senderKeys,
                                group = group,
                                item = item,
                                plaintext = result.plaintext,
                                nowMs = nowMs,
                            )
                            .also { applied ->
                                val tag =
                                    if (applied is AtomicBroadcastOutcome.ControlHandled)
                                        "control_handled"
                                    else "committed_message"
                                logBroadcast(tag, group.id, item.seq, item.kind)
                            }
                    is BroadcastDecryptResult.MissingSenderKey -> {
                        senderKeys.quarantineBroadcastInTransaction(
                            toQuarantined(group.id, item, nowMs)
                        )
                        logBroadcast("missing_sender_key", group.id, item.seq, item.kind)
                        AtomicBroadcastOutcome.MissingKey(result.senderId)
                    }
                    is BroadcastDecryptResult.Duplicate -> {
                        logBroadcast("duplicate", group.id, item.seq, item.kind)
                        AtomicBroadcastOutcome.Duplicate
                    }
                    is BroadcastDecryptResult.Invalid -> {
                        senderKeys.removeQuarantinedInTransaction(group.id, item.seq)
                        logBroadcast("invalid_decrypt", group.id, item.seq, item.kind)
                        AtomicBroadcastOutcome.Ignored
                    }
                }
            }
        } catch (quarantine: ControlQuarantineRollbackException) {
            senderKeys.quarantineBroadcast(toQuarantined(group.id, item, nowMs))
            if (quarantine.requiresRotation) {
                senderKeys.markRotationRequired(
                    group.id,
                    SenderKeyRotationReason.MEMBER_REMOVED.wire,
                )
            }
            logBroadcast("control_quarantined", group.id, item.seq, item.kind)
            AtomicBroadcastOutcome.Ignored
        } catch (_: BroadcastBindingRollbackException) {
            senderKeys.removeQuarantined(group.id, item.seq)
            logBroadcast("binding_rollback", group.id, item.seq, item.kind)
            AtomicBroadcastOutcome.Ignored
        }
    }

    private fun logBroadcast(reason: String, groupId: UUID, seq: Long, kind: String) {
        runCatching {
            Log.i(
                "GroupsV2Broadcast",
                "gid=${groupId.toString().take(8)} seq=$seq kind=$kind outcome=$reason",
            )
        }
    }

    private fun applyDecryptedInTransaction(
        store: GroupsStore,
        membership: GroupsMembership,
        senderKeys: GroupsV2SenderKeys,
        group: GroupSnapshot,
        item: BroadcastItem,
        plaintext: ByteArray,
        nowMs: Long,
    ): AtomicBroadcastOutcome {
        if (item.kind == "control") {
            val control =
                try {
                    val obj =
                        CollabJsonValue.parse(plaintext.toString(Charsets.UTF_8))
                            as? CollabJsonValue.Obj
                            ?: throw IllegalArgumentException("Malformed CompactGroupControl JSON")
                    val parsed = CompactGroupControl.fromJsonObject(obj)
                    require(UUID.fromString(parsed.groupId) == group.id) {
                        "CompactGroupControl group_id mismatch"
                    }
                    require(UUID.fromString(parsed.actorId) == item.senderId) {
                        "CompactGroupControl actor_id mismatch"
                    }
                    parsed
                } catch (err: Exception) {
                    throw BroadcastBindingRollbackException("Invalid control binding", err)
                }
            applyIncomingControlInTransaction(
                store,
                membership,
                senderKeys,
                group,
                item,
                control,
                nowMs,
            )
            return AtomicBroadcastOutcome.ControlHandled
        }

        val decoded =
            try {
                decodeAndVerifyBroadcast(group, item, plaintext, nowMs)
            } catch (err: Exception) {
                throw BroadcastBindingRollbackException("Invalid broadcast binding", err)
            }
        val saved = decoded.message
        if (store.messageInTransaction(group.id, saved.id) == null) {
            val effectiveSaved =
                if (
                    saved.delivery == GroupDelivery.RECEIVED &&
                        saved.sender != store.vault.account &&
                        !saved.features.isNonTimelineEvent
                ) {
                    val holdOutcome =
                        EtiquetteHoldStore.evaluateIncomingGroupInTransaction(
                            vault = store.vault,
                            groupId = group.id,
                            sender = saved.sender,
                            messageId = saved.id,
                            createdAtMs = saved.createdAt,
                            nowMs = nowMs,
                            etiquette = saved.features.etiquette,
                            transportSilent = item.silent,
                            isNonTimelineControl = false,
                        )
                    val resolvedSilent =
                        if (saved.features.etiquette != null) {
                            holdOutcome.isSilent ||
                                saved.features.etiquette.mode ==
                                    co.fallsoft.vipi.etiquette.EtiquetteMode.SILENT
                        } else {
                            holdOutcome.isSilent || item.silent
                        }
                    saved.copy(silent = resolvedSilent)
                } else {
                    saved
                }
            store.saveMessageInTransaction(effectiveSaved)
            Wave6BChatHooks.onGroupReceiveInTransaction(
                vault = store.vault,
                groupId = group.id,
                sender = item.senderId,
                payload = decoded.featurePayload,
                features = effectiveSaved.features,
                nowMs = nowMs,
            )
            decoded.featurePayload.opt(CustomSoundStore.WIRE_FIELD_NAME)?.let { rawSound ->
                val senderBlocked =
                    co.fallsoft.vipi.chat.MessageRequests.isBlockedInTransaction(
                        store.vault,
                        item.senderId,
                    )
                val senderRecovery =
                    store.vault.get("peer-recovery-needed", item.senderId.toString()) != null
                CustomSoundStore.receiveGroupInTransaction(
                    vault = store.vault,
                    groupId = group.id,
                    rawField = rawSound,
                    nowMs = nowMs,
                    isBlocked = senderBlocked,
                    hasRecovery = senderRecovery,
                )
            }
            return AtomicBroadcastOutcome.CommittedMessage(effectiveSaved)
        }
        return AtomicBroadcastOutcome.CommittedMessage(saved)
    }

    private fun applyIncomingControlInTransaction(
        store: GroupsStore,
        membership: GroupsMembership,
        senderKeys: GroupsV2SenderKeys,
        group: GroupSnapshot,
        item: BroadcastItem,
        control: CompactGroupControl,
        nowMs: Long,
    ) {
        val currentBefore = membership.currentInTransaction(group.id)
        val applyResult = runCatching {
            membership.applyCompactControlInTransaction(
                control = control,
                group = group.id,
                currentEpoch = item.epoch,
                authenticatedSender = item.senderId,
                maxMembers = group.maxMembers,
                envelopeEpoch = item.epoch,
            )
        }
        if (applyResult.isFailure) {
            val err = applyResult.exceptionOrNull()
            val code = (err as? GroupsV2ValidationException)?.code
            val isFutureRevision =
                code == GroupsV2ValidationError.REVISION_MISMATCH &&
                    currentBefore != null &&
                    control.fromRevision > currentBefore.revision
            val isDuplicateApplied =
                code == GroupsV2ValidationError.REVISION_MISMATCH &&
                    currentBefore != null &&
                    control.toRevision <= currentBefore.revision &&
                    membership.historyInTransaction(group.id, control.toRevision)?.let { hist ->
                        GroupsV2RosterHash.compute(
                            hist.toV2Roster(control.epoch, group.maxMembers)
                        ) == control.nextRosterHash
                    } == true
            if (currentBefore == null || isFutureRevision) {
                throw ControlQuarantineRollbackException(
                    requiresRotation =
                        control.action == CompactGroupControlAction.REMOVE ||
                            control.rotateSenderKey
                )
            } else if (!isDuplicateApplied) {
                val rejection =
                    GroupsStore.bytes(
                        JSONObject()
                            .put("sender", item.senderId.toString())
                            .put("action", control.action.wire)
                            .put("code", code?.wire ?: "control_rejected")
                            .put("reason", err?.message ?: "CompactGroupControl validation failed")
                            .put("seq", item.seq)
                            .put("created_at", nowMs)
                    )
                store.vault.put("group-last-rejection", group.id.toString(), rejection)
                if (
                    code in
                        setOf(
                            GroupsV2ValidationError.PREV_ROSTER_HASH_MISMATCH,
                            GroupsV2ValidationError.NEXT_ROSTER_HASH_MISMATCH,
                            GroupsV2ValidationError.INVALID_ROSTER,
                        )
                ) {
                    store.vault.put("group-membership-conflict", group.id.toString(), rejection)
                }
            }
        }
        if (applyResult.isSuccess) {
            if (control.action == CompactGroupControlAction.REMOVE) {
                for (rawUid in control.delta.removed) {
                    runCatching { UUID.fromString(rawUid) }
                        .getOrNull()
                        ?.let { uid ->
                            senderKeys.clearPeerSenderKeyStateInTransaction(group.id, uid)
                        }
                }
            } else if (control.action == CompactGroupControlAction.ADD) {
                for (added in control.delta.added) {
                    runCatching { UUID.fromString(added.canonicalUserId) }
                        .getOrNull()
                        ?.let { uid ->
                            senderKeys.clearPeerSenderKeyStateInTransaction(group.id, uid)
                        }
                }
            }
        }
        if (control.action == CompactGroupControlAction.REMOVE || control.rotateSenderKey) {
            senderKeys.markRotationRequiredInTransaction(
                group.id,
                SenderKeyRotationReason.MEMBER_REMOVED.wire,
            )
        }
    }
}
