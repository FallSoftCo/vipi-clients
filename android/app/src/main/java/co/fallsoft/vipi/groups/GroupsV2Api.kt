package co.fallsoft.vipi.groups

import co.fallsoft.vipi.etiquette.GroupEtiquettePreference
import co.fallsoft.vipi.etiquette.GroupEtiquettePreferenceMode
import co.fallsoft.vipi.etiquette.WireDeliveryMode
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.ServiceFailure
import java.time.Instant
import java.time.OffsetDateTime
import java.util.Base64
import java.util.Locale
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/*
 * GroupsV2Api — typed REST client for all Universal Groups v2 endpoints matching backend
 * `vipi/groups/routes_v2.py` and `vipi/groups/schemas.py` byte-for-byte.
 *
 * Ownership: Wire serialization/deserialization for `/keys/claim`, `/broadcast`, `/broadcast/ack`,
 * `/push-level`, `/skdm`, `/skdm-request`, `/upgrade-v2`, `/join-requests/approve`,
 * `/join-requests/decline`, and delta `GET /v1/groups/{id}?since_epoch=E`.
 */
internal sealed class GroupDetailDeltaResult {
    data class Unchanged(
        val id: UUID,
        val epoch: Int,
        val protocolVersion: Int,
        val broadcastSeq: Long,
        val lastAckedSeq: Long,
        val pushLevel: GroupPushLevel,
        val memberCount: Int,
        val etiquetteMode: GroupEtiquettePreferenceMode = GroupEtiquettePreferenceMode.DEFAULT,
        val burstHoldSeconds: Int? = null,
    ) : GroupDetailDeltaResult()

    data class Full(val snapshot: GroupSnapshot) : GroupDetailDeltaResult()
}

internal data class GroupPushLevelResult(
    val pushLevel: GroupPushLevel,
    val etiquette: GroupEtiquettePreference = GroupEtiquettePreference.DEFAULT,
)

internal sealed class GroupInviteLinkJoinResult {
    data class Joined(val snapshot: GroupSnapshot) : GroupInviteLinkJoinResult()

    data class PendingApproval(val groupId: UUID, val requestId: UUID) : GroupInviteLinkJoinResult()
}

internal data class GroupKeyClaimSkipped(val userId: UUID, val reason: String)

internal data class GroupKeyClaimResult(
    val groupId: UUID,
    val bundles: List<JSONObject>,
    val skipped: List<GroupKeyClaimSkipped>,
)

internal data class BroadcastSendRequest(
    val messageId: UUID,
    val expectedEpoch: Int,
    val kind: String = "message",
    val cipherType: Int = GroupsV2SenderKeys.SENDER_KEY_CIPHER_TYPE,
    val ciphertext: ByteArray,
    val attachmentIds: List<UUID> = emptyList(),
    val mentionUserIds: List<UUID> = emptyList(),
    val silent: Boolean = false,
    val createdAtMs: Long? = null,
    val wakeBucketAtMs: Long? = null,
    val deliveryMode: WireDeliveryMode? = null,
    val burstHoldSeconds: Int? = null,
    val memberWakeBucketsMs: Map<UUID, Long> = emptyMap(),
    val memberDeliveryModes: Map<UUID, WireDeliveryMode> = emptyMap(),
    val memberBurstHoldSeconds: Map<UUID, Int> = emptyMap(),
) {
    fun toJson(): JSONObject {
        require(kind in setOf("message", "control"))
        require(cipherType == GroupsV2SenderKeys.SENDER_KEY_CIPHER_TYPE)
        require(ciphertext.size in 32..GroupsV2SenderKeys.MAX_BROADCAST_CIPHERTEXT_BYTES)
        require(attachmentIds.size <= MAX_ATTACHMENT_IDS)
        require(mentionUserIds.size <= GroupsV2Policy.MAX_MENTIONS_PER_MESSAGE)
        return JSONObject()
            .put("message_id", messageId.toString().lowercase(Locale.ROOT))
            .put("expected_epoch", expectedEpoch)
            .put("kind", kind)
            .put("cipher_type", cipherType)
            .put("ciphertext", Base64.getEncoder().encodeToString(ciphertext))
            .put(
                "attachment_ids",
                JSONArray(attachmentIds.map { it.toString().lowercase(Locale.ROOT) }),
            )
            .put(
                "mention_user_ids",
                JSONArray(
                    mentionUserIds.distinct().take(GroupsV2Policy.MAX_MENTIONS_PER_MESSAGE).map {
                        it.toString().lowercase(Locale.ROOT)
                    }
                ),
            )
            .put("silent", silent)
            .also { obj ->
                createdAtMs?.let { obj.put("created_at", Instant.ofEpochMilli(it).toString()) }
                deliveryMode?.let { obj.put("delivery_mode", it.wireName) }
                wakeBucketAtMs?.let {
                    obj.put("wake_bucket_at", Instant.ofEpochMilli(it).toString())
                }
                burstHoldSeconds?.let { obj.put("burst_hold_seconds", it) }
                if (memberWakeBucketsMs.isNotEmpty()) {
                    val wakes = JSONObject()
                    for ((uid, wakeMs) in memberWakeBucketsMs) {
                        wakes.put(
                            uid.toString().lowercase(Locale.ROOT),
                            Instant.ofEpochMilli(wakeMs).toString(),
                        )
                    }
                    obj.put("member_wake_buckets", wakes)
                }
                if (memberDeliveryModes.isNotEmpty()) {
                    val modes = JSONObject()
                    for ((uid, mode) in memberDeliveryModes) {
                        modes.put(uid.toString().lowercase(Locale.ROOT), mode.wireName)
                    }
                    obj.put("member_delivery_modes", modes)
                }
                if (memberBurstHoldSeconds.isNotEmpty()) {
                    val holds = JSONObject()
                    for ((uid, holdSec) in memberBurstHoldSeconds) {
                        holds.put(uid.toString().lowercase(Locale.ROOT), holdSec)
                    }
                    obj.put("member_burst_hold_seconds", holds)
                }
            }
    }

    companion object {
        const val MAX_ATTACHMENT_IDS = 8
    }
}

internal data class BroadcastReceipt(
    val groupId: UUID,
    val seq: Long,
    val messageId: UUID,
    val epoch: Int,
    val kind: String,
    val createdAt: String,
    val expiresAt: String,
    val admitted: Boolean,
) {
    companion object {
        fun parse(o: JSONObject) =
            BroadcastReceipt(
                groupId = o.uuid("group_id"),
                seq = o.getLong("seq"),
                messageId = o.uuid("message_id"),
                epoch = o.getInt("epoch"),
                kind = o.getString("kind"),
                createdAt = o.getString("created_at"),
                expiresAt = o.getString("expires_at"),
                admitted = o.getBoolean("admitted"),
            )
    }
}

internal data class BroadcastItem(
    val seq: Long,
    val messageId: UUID,
    val senderId: UUID,
    val senderDeviceId: UUID,
    val epoch: Int,
    val kind: String,
    val cipherType: Int,
    val ciphertextB64: String,
    val attachmentIds: List<UUID>,
    val silent: Boolean,
    val createdAtMs: Long,
    val expiresAt: String,
) {
    fun ciphertextBytes(): ByteArray = Base64.getDecoder().decode(ciphertextB64)

    companion object {
        fun parse(o: JSONObject): BroadcastItem {
            val attArr = o.optJSONArray("attachment_ids") ?: JSONArray()
            val attachments =
                (0 until attArr.length()).mapNotNull { idx ->
                    runCatching { UUID.fromString(attArr.getString(idx)) }.getOrNull()
                }
            return BroadcastItem(
                seq = o.getLong("seq"),
                messageId = o.uuid("message_id"),
                senderId = o.uuid("sender_id"),
                senderDeviceId = o.uuid("sender_device_id"),
                epoch = o.getInt("epoch"),
                kind = o.getString("kind"),
                cipherType = o.getInt("cipher_type"),
                ciphertextB64 = o.getString("ciphertext"),
                attachmentIds = attachments,
                silent = o.optBoolean("silent", false),
                createdAtMs = Instant.parse(o.getString("created_at")).toEpochMilli(),
                expiresAt = o.getString("expires_at"),
            )
        }
    }
}

internal data class BroadcastPage(
    val groupId: UUID,
    val latestSeq: Long,
    val joinedSeq: Long,
    val lastAckedSeq: Long,
    val hasMore: Boolean,
    val messages: List<BroadcastItem>,
) {
    companion object {
        fun parse(o: JSONObject) =
            BroadcastPage(
                groupId = o.uuid("group_id"),
                latestSeq = o.getLong("latest_seq"),
                joinedSeq = o.getLong("joined_seq"),
                lastAckedSeq = o.getLong("last_acked_seq"),
                hasMore = o.getBoolean("has_more"),
                messages = o.getJSONArray("messages").objects().map(BroadcastItem::parse),
            )
    }
}

internal data class BroadcastAckResult(
    val groupId: UUID,
    val lastAckedSeq: Long,
    val latestSeq: Long,
) {
    companion object {
        fun parse(o: JSONObject) =
            BroadcastAckResult(
                groupId = o.uuid("group_id"),
                lastAckedSeq = o.getLong("last_acked_seq"),
                latestSeq = o.getLong("latest_seq"),
            )
    }
}

internal data class SkdmBatchResult(
    val groupId: UUID,
    val epoch: Int,
    val delivered: List<UUID>,
    val skippedBlocked: List<UUID>,
    val skippedStaleDevice: List<UUID>,
) {
    companion object {
        fun parse(o: JSONObject): SkdmBatchResult {
            fun uuidList(key: String): List<UUID> {
                val arr = o.optJSONArray(key) ?: return emptyList()
                return (0 until arr.length()).map { UUID.fromString(arr.getString(it)) }
            }
            return SkdmBatchResult(
                groupId = o.uuid("group_id"),
                epoch = o.getInt("epoch"),
                delivered = uuidList("delivered"),
                skippedBlocked = uuidList("skipped_blocked"),
                skippedStaleDevice = uuidList("skipped_stale_device"),
            )
        }
    }
}

internal data class SkdmRequestResult(
    val groupId: UUID,
    val requesterId: UUID,
    val requesterDeviceId: UUID,
    val notified: List<UUID>,
    val skipped: List<UUID>,
) {
    companion object {
        fun parse(o: JSONObject): SkdmRequestResult {
            fun uuidList(key: String): List<UUID> {
                val arr = o.optJSONArray(key) ?: return emptyList()
                return (0 until arr.length()).map { UUID.fromString(arr.getString(it)) }
            }
            return SkdmRequestResult(
                groupId = o.uuid("group_id"),
                requesterId = o.uuid("requester_id"),
                requesterDeviceId = o.uuid("requester_device_id"),
                notified = uuidList("notified"),
                skipped = uuidList("skipped"),
            )
        }
    }
}

internal data class PendingSkdmRequest(
    val groupId: UUID,
    val requesterId: UUID,
    val requesterDeviceId: UUID,
    val requestedAt: String,
    val requestedAtMs: Long? = null,
) {
    companion object {
        fun parse(o: JSONObject): PendingSkdmRequest {
            val rawRequestedAt = o.optNonNullString("requested_at")
            require(!rawRequestedAt.isNullOrBlank()) { "Missing requested_at on SKDM request" }
            val parsedMs = OffsetDateTime.parse(rawRequestedAt).toInstant().toEpochMilli()
            return PendingSkdmRequest(
                groupId = o.canonicalLowerUuid("group_id"),
                requesterId = o.canonicalLowerUuid("requester_id"),
                requesterDeviceId = o.canonicalLowerUuid("requester_device_id"),
                requestedAt = rawRequestedAt,
                requestedAtMs = parsedMs,
            )
        }

        fun parseResponse(response: JSONObject): List<PendingSkdmRequest> =
            response.getJSONArray("requests").objects().map(PendingSkdmRequest::parse)

        fun parseResponseJson(rawJson: String): List<PendingSkdmRequest> {
            require(rawJson.trimStart().startsWith('{')) {
                "SKDM requests response must be a JSON object"
            }
            return parseResponse(JSONObject(rawJson))
        }
    }
}

internal class GroupsV2Api(
    private val transport: ChatTransport,
    private val device: DeviceCredential,
) {
    suspend fun detailDelta(groupId: UUID, sinceEpoch: Int?): GroupDetailDeltaResult {
        val query = sinceEpoch?.let { mapOf("since_epoch" to it.toString()) } ?: emptyMap()
        val response = transport.request("GET", "/v1/groups/$groupId", null, device, query)
        if (response.optBoolean("unchanged", false)) {
            val count = response.optInt("member_count", 1)
            val push =
                response
                    .optNonNullString("push_level")
                    ?.takeIf { it.isNotEmpty() }
                    ?.let(GroupPushLevel::fromWire)
                    ?: GroupsV2Policy.behaviorFor(count).defaultPushLevel
            val rawBurstHold =
                if (response.has("burst_hold_seconds") && !response.isNull("burst_hold_seconds")) {
                    response.optInt("burst_hold_seconds", 0).takeIf { it > 0 }
                } else null
            val etiquettePref =
                GroupEtiquettePreference.fromWire(
                    response.optNonNullString("etiquette_mode"),
                    rawBurstHold,
                )
            return GroupDetailDeltaResult.Unchanged(
                id = response.uuid("id"),
                epoch = response.getInt("epoch"),
                protocolVersion = response.optInt("protocol_version", 2),
                broadcastSeq = response.optLong("broadcast_seq", 0L),
                lastAckedSeq = response.optLong("last_acked_seq", 0L),
                pushLevel = push,
                memberCount = count,
                etiquetteMode = etiquettePref.mode,
                burstHoldSeconds = etiquettePref.effectiveBurstHoldSeconds,
            )
        }
        return GroupDetailDeltaResult.Full(GroupSnapshot.parse(response))
    }

    suspend fun claimGroupKeys(
        groupId: UUID,
        claims: List<Pair<UUID, UUID>>,
    ): GroupKeyClaimResult {
        require(claims.size in 1..MAX_KEY_CLAIM_BATCH) {
            "Group key claim batch must contain 1..$MAX_KEY_CLAIM_BATCH entries"
        }
        val claimsArr =
            JSONArray().apply {
                claims.forEach { (userId, requestId) ->
                    put(
                        JSONObject()
                            .put("user_id", userId.toString().lowercase(Locale.ROOT))
                            .put("request_id", requestId.toString().lowercase(Locale.ROOT))
                    )
                }
            }
        val response =
            transport.request(
                "POST",
                "/v1/groups/$groupId/keys/claim",
                JSONObject().put("claims", claimsArr),
                device,
            )
        val bundles = response.optJSONArray("bundles")?.objects().orEmpty()
        val skipped =
            response.optJSONArray("skipped")?.objects().orEmpty().map {
                GroupKeyClaimSkipped(it.uuid("user_id"), it.getString("reason"))
            }
        return GroupKeyClaimResult(response.uuid("group_id"), bundles, skipped)
    }

    suspend fun sendBroadcast(groupId: UUID, input: BroadcastSendRequest): BroadcastReceipt {
        val response =
            transport.request("POST", "/v1/groups/$groupId/broadcast", input.toJson(), device)
        return BroadcastReceipt.parse(response)
    }

    suspend fun fetchBroadcast(
        groupId: UUID,
        afterSeq: Long = 0L,
        limit: Int = DEFAULT_BROADCAST_PAGE_LIMIT,
    ): BroadcastPage {
        val clampedLimit = limit.coerceIn(1, MAX_BROADCAST_PAGE_LIMIT)
        val response =
            transport.request(
                "GET",
                "/v1/groups/$groupId/broadcast",
                null,
                device,
                mapOf(
                    "after_seq" to afterSeq.coerceAtLeast(0L).toString(),
                    "limit" to clampedLimit.toString(),
                ),
            )
        return BroadcastPage.parse(response)
    }

    suspend fun ackBroadcast(groupId: UUID, seq: Long): BroadcastAckResult {
        val response =
            transport.request(
                "POST",
                "/v1/groups/$groupId/broadcast/ack",
                JSONObject().put("seq", seq.coerceAtLeast(0L)),
                device,
            )
        return BroadcastAckResult.parse(response)
    }

    suspend fun setPushLevel(groupId: UUID, level: GroupPushLevel): GroupPushLevel =
        setGroupEtiquette(groupId = groupId, pushLevel = level, etiquette = null).pushLevel

    suspend fun setGroupEtiquette(
        groupId: UUID,
        pushLevel: GroupPushLevel? = null,
        etiquette: GroupEtiquettePreference? = null,
    ): GroupPushLevelResult {
        require(pushLevel != null || etiquette != null) {
            "At least one of pushLevel or etiquette must be provided"
        }
        val body = JSONObject()
        pushLevel?.let { body.put("push_level", it.wire) }
        etiquette?.normalized()?.let { pref ->
            body.put("etiquette_mode", pref.mode.wireName)
            if (pref.mode == GroupEtiquettePreferenceMode.HOLD_BURST) {
                pref.effectiveBurstHoldSeconds?.let { body.put("burst_hold_seconds", it) }
            }
        }
        val response =
            transport.request(
                "PUT",
                "/v1/groups/$groupId/push-level",
                body,
                device,
            )
        val resolvedPush =
            response.optNonNullString("push_level")?.let(GroupPushLevel::fromWire)
                ?: pushLevel
                ?: GroupPushLevel.ALL
        val rawHold =
            if (response.has("burst_hold_seconds") && !response.isNull("burst_hold_seconds")) {
                response.optInt("burst_hold_seconds", 0).takeIf { it > 0 }
            } else null
        val resolvedEtiquette =
            if (response.has("etiquette_mode") && !response.isNull("etiquette_mode")) {
                GroupEtiquettePreference.fromWire(
                    response.optNonNullString("etiquette_mode"),
                    rawHold,
                )
            } else {
                etiquette?.normalized() ?: GroupEtiquettePreference.DEFAULT
            }
        return GroupPushLevelResult(pushLevel = resolvedPush, etiquette = resolvedEtiquette)
    }

    suspend fun sendSkdmBatch(
        groupId: UUID,
        epoch: Int,
        envelopes: List<JSONObject>,
        createdAtMs: Long? = null,
    ): SkdmBatchResult {
        require(envelopes.size in 1..MAX_SKDM_BATCH) {
            "SKDM batch must contain 1..$MAX_SKDM_BATCH envelopes"
        }
        val body =
            JSONObject()
                .put("epoch", epoch)
                .put("envelopes", JSONArray().apply { envelopes.forEach(::put) })
                .also { obj ->
                    createdAtMs?.let { obj.put("created_at", Instant.ofEpochMilli(it).toString()) }
                }
        val response = transport.request("POST", "/v1/groups/$groupId/skdm", body, device)
        return SkdmBatchResult.parse(response)
    }

    suspend fun requestSkdm(groupId: UUID, senderUserIds: List<UUID>): SkdmRequestResult {
        val unique = senderUserIds.distinct()
        require(unique.size in 1..MAX_SKDM_REQUEST_SENDERS) {
            "SKDM request must contain 1..$MAX_SKDM_REQUEST_SENDERS senders"
        }
        val body =
            JSONObject()
                .put(
                    "sender_user_ids",
                    JSONArray(unique.map { it.toString().lowercase(Locale.ROOT) }),
                )
        val response = transport.request("POST", "/v1/groups/$groupId/skdm-request", body, device)
        return SkdmRequestResult.parse(response)
    }

    suspend fun pendingSkdmRequests(): List<PendingSkdmRequest> =
        try {
            val response = transport.request("GET", "/v1/groups/skdm-requests", null, device)
            PendingSkdmRequest.parseResponse(response)
        } catch (failure: ServiceFailure) {
            if (failure.status == 404) emptyList() else throw failure
        }

    suspend fun upgradeToV2(groupId: UUID): GroupSnapshot =
        GroupSnapshot.parse(
            transport.request("POST", "/v1/groups/$groupId/upgrade-v2", null, device)
        )

    suspend fun approveJoinRequests(
        groupId: UUID,
        requestId: UUID,
        expectedEpoch: Int,
        joinRequestIds: List<UUID>,
    ): GroupSnapshot {
        val unique = joinRequestIds.distinct()
        require(unique.size in 1..MAX_JOIN_APPROVAL_BATCH) {
            "Join approval batch must contain 1..$MAX_JOIN_APPROVAL_BATCH requests"
        }
        val body =
            JSONObject()
                .put("request_id", requestId.toString().lowercase(Locale.ROOT))
                .put("expected_epoch", expectedEpoch)
                .put(
                    "join_request_ids",
                    JSONArray(unique.map { it.toString().lowercase(Locale.ROOT) }),
                )
        return GroupSnapshot.parse(
            transport.request("POST", "/v1/groups/$groupId/join-requests/approve", body, device)
        )
    }

    suspend fun declineJoinRequest(
        groupId: UUID,
        joinRequestId: UUID,
        requestId: UUID,
        expectedEpoch: Int,
    ): Int {
        val body =
            JSONObject()
                .put("request_id", requestId.toString().lowercase(Locale.ROOT))
                .put("expected_epoch", expectedEpoch)
        val response =
            transport.request(
                "POST",
                "/v1/groups/$groupId/join-requests/$joinRequestId/decline",
                body,
                device,
            )
        require(response.optBoolean("declined", true))
        return response.getInt("epoch")
    }

    companion object {
        const val MAX_KEY_CLAIM_BATCH = 50
        const val MAX_SKDM_BATCH = 100
        const val MAX_SKDM_REQUEST_SENDERS = 50
        const val MAX_JOIN_APPROVAL_BATCH = 50
        const val DEFAULT_BROADCAST_PAGE_LIMIT = 100
        const val MAX_BROADCAST_PAGE_LIMIT = 200
    }
}
