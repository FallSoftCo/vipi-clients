package co.fallsoft.vipi.broadcasts

import co.fallsoft.vipi.chat.parseCanonicalUuid

/** Single device target in `POST /v1/broadcasts`. */
data class BroadcastRecipientWireTarget(
    val recipientId: String,
    val recipientDeviceId: String,
    val sealedHeader: ByteArray? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BroadcastRecipientWireTarget) return false
        return recipientId == other.recipientId &&
            recipientDeviceId == other.recipientDeviceId &&
            ((sealedHeader == null && other.sealedHeader == null) ||
                (sealedHeader != null &&
                    other.sealedHeader != null &&
                    sealedHeader.contentEquals(other.sealedHeader)))
    }

    override fun hashCode(): Int {
        var result = recipientId.hashCode()
        result = 31 * result + recipientDeviceId.hashCode()
        result = 31 * result + (sealedHeader?.contentHashCode() ?: 0)
        return result
    }
}

/** Validated `POST /v1/broadcasts` request with deduplicated recipients and clamped TTL. */
data class BroadcastSendRequest(
    val broadcastId: String,
    val distributionId: String?,
    val circleSlot: Int?,
    val kind: String?,
    val ciphertext: ByteArray,
    val mediaBlobId: String?,
    val ttlSeconds: Int,
    val silent: Boolean,
    val recipients: List<BroadcastRecipientWireTarget>,
) {
    val computedDistributionHash: String
        get() = BroadcastsPolicy.distributionHash(distributionId, circleSlot)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BroadcastSendRequest) return false
        return broadcastId == other.broadcastId &&
            distributionId == other.distributionId &&
            circleSlot == other.circleSlot &&
            kind == other.kind &&
            ciphertext.contentEquals(other.ciphertext) &&
            mediaBlobId == other.mediaBlobId &&
            ttlSeconds == other.ttlSeconds &&
            silent == other.silent &&
            recipients == other.recipients
    }

    override fun hashCode(): Int {
        var res = broadcastId.hashCode()
        res = 31 * res + (distributionId?.hashCode() ?: 0)
        res = 31 * res + (circleSlot ?: -1)
        res = 31 * res + (kind?.hashCode() ?: 0)
        res = 31 * res + ciphertext.contentHashCode()
        res = 31 * res + (mediaBlobId?.hashCode() ?: 0)
        res = 31 * res + ttlSeconds
        res = 31 * res + silent.hashCode()
        res = 31 * res + recipients.hashCode()
        return res
    }
}

/** Validated `POST /v1/broadcasts` server receipt. */
data class BroadcastSendReceipt(
    val broadcastId: String,
    val deliveredCount: Int,
    val expiresAtIso: String,
    val expiresAtMs: Long,
    val silent: Boolean,
)

/** Single opaque broadcast item returned by `GET /v1/broadcasts` (zero `sender_id`). */
data class BroadcastWireItem(
    val broadcastId: String,
    val distributionHash: String,
    val circleSlot: Int?,
    val kind: String?,
    val ciphertext: ByteArray,
    val sealedHeader: ByteArray?,
    val mediaBlobId: String?,
    val silent: Boolean,
    val createdAtIso: String,
    val createdAtMs: Long,
    val expiresAtIso: String,
    val expiresAtMs: Long,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BroadcastWireItem) return false
        return broadcastId == other.broadcastId &&
            distributionHash == other.distributionHash &&
            circleSlot == other.circleSlot &&
            kind == other.kind &&
            ciphertext.contentEquals(other.ciphertext) &&
            ((sealedHeader == null && other.sealedHeader == null) ||
                (sealedHeader != null &&
                    other.sealedHeader != null &&
                    sealedHeader.contentEquals(other.sealedHeader))) &&
            mediaBlobId == other.mediaBlobId &&
            silent == other.silent &&
            createdAtMs == other.createdAtMs &&
            expiresAtMs == other.expiresAtMs
    }

    override fun hashCode(): Int {
        var res = broadcastId.hashCode()
        res = 31 * res + distributionHash.hashCode()
        res = 31 * res + ciphertext.contentHashCode()
        res = 31 * res + createdAtMs.hashCode()
        res = 31 * res + expiresAtMs.hashCode()
        return res
    }
}

/** Keyset-paginated `GET /v1/broadcasts` response. */
data class BroadcastFetchResponse(
    val broadcasts: List<BroadcastWireItem>,
    val hasMore: Boolean,
    val nextCursor: String?,
)

/** Validated `POST /v1/broadcasts/ack` batch request (`1..100` deduplicated canonical UUIDs). */
data class BroadcastAckRequest(val broadcastIds: List<String>)

/** Validated `POST /v1/broadcasts/ack` response. */
data class BroadcastAckResponse(
    val acknowledgedCount: Int,
    val acknowledgedIds: List<String>,
)

/**
 * Strict wire codec matching `vipi-backend` (`723bb874`) `schemas.py`, `routes.py`, & `service.py`.
 */
object BroadcastsWireCodec {
    private val SEND_KEYS =
        setOf(
            "broadcast_id",
            "id",
            "distribution_id",
            "circle_slot",
            "kind",
            "ciphertext",
            "media_blob_id",
            "ttl_seconds",
            "silent",
            "recipients",
        )
    private val RECIPIENT_KEYS =
        setOf("recipient_id", "recipient_device_id", "device_id", "sealed_header")
    private val RECEIPT_KEYS = setOf("broadcast_id", "delivered_count", "expires_at", "silent")
    private val ITEM_KEYS =
        setOf(
            "broadcast_id",
            "distribution_hash",
            "circle_slot",
            "kind",
            "ciphertext",
            "sealed_header",
            "media_blob_id",
            "silent",
            "created_at",
            "expires_at",
        )
    private val FETCH_KEYS = setOf("broadcasts", "has_more", "next_cursor")
    private val ACK_REQ_KEYS = setOf("broadcast_ids", "ids", "broadcast_id")
    private val ACK_RES_KEYS = setOf("acknowledged_count", "acknowledged_ids")

    private fun checkAllowedKeys(
        obj: BroadcastJson.ObjVal,
        allowed: Set<String>,
    ): String? {
        for (key in obj.entries.keys) {
            if (BroadcastsPolicy.isSenderLeakKey(key)) return "forbidden_sender_metadata"
            if (key !in allowed) return "unexpected_wire_field"
        }
        return null
    }

    fun validateAndBuildSendRequest(
        broadcastId: String,
        ciphertext: ByteArray,
        recipients: List<BroadcastRecipientWireTarget>,
        actorId: String,
        actorDeviceId: String,
        distributionId: String? = null,
        circleSlot: Int? = null,
        kind: String? = null,
        mediaBlobId: String? = null,
        ttlSeconds: Int = BroadcastsPolicy.DEFAULT_TTL_SECONDS,
        silent: Boolean = true,
    ): BroadcastCodecResult<BroadcastSendRequest> {
        val cleanActor =
            parseCanonicalUuid(actorId)?.toString()
                ?: return BroadcastCodecResult.Err("invalid_actor_id")
        val cleanActorDevice =
            parseCanonicalUuid(actorDeviceId)?.toString()
                ?: return BroadcastCodecResult.Err("invalid_actor_device_id")
        val cleanBid =
            parseCanonicalUuid(broadcastId)?.toString()
                ?: return BroadcastCodecResult.Err("invalid_broadcast_id")
        if (!silent) return BroadcastCodecResult.Err("broadcast_must_be_silent")
        if (distributionId != null && !BroadcastsPolicy.isValidDistributionId(distributionId)) {
            return BroadcastCodecResult.Err("invalid_distribution_id")
        }
        if (
            circleSlot != null &&
                circleSlot !in BroadcastsPolicy.MIN_CIRCLE_SLOT..BroadcastsPolicy.MAX_CIRCLE_SLOT
        ) {
            return BroadcastCodecResult.Err("invalid_circle_slot")
        }
        if (kind != null && !BroadcastsPolicy.isValidKindSlug(kind)) {
            return BroadcastCodecResult.Err("invalid_broadcast_kind")
        }
        val cleanMediaId =
            if (mediaBlobId != null) {
                parseCanonicalUuid(mediaBlobId)?.toString()
                    ?: return BroadcastCodecResult.Err("invalid_media_blob_id")
            } else {
                null
            }
        if (ciphertext.size < BroadcastsPolicy.MIN_CIPHERTEXT_BYTES) {
            return BroadcastCodecResult.Err("invalid_ciphertext_size")
        }
        if (ciphertext.size > BroadcastsPolicy.MAX_CIPHERTEXT_BYTES) {
            return BroadcastCodecResult.Err("broadcast_payload_too_large")
        }
        val clampedTtl =
            BroadcastsPolicy.clampTtlSeconds(ttlSeconds)
                ?: return BroadcastCodecResult.Err("invalid_broadcast_ttl")
        return when (val deduped = deduplicateTargets(recipients, cleanActor, cleanActorDevice)) {
            is BroadcastCodecResult.Err -> deduped
            is BroadcastCodecResult.Ok ->
                BroadcastCodecResult.Ok(
                    BroadcastSendRequest(
                        broadcastId = cleanBid,
                        distributionId = distributionId,
                        circleSlot = circleSlot,
                        kind = kind,
                        ciphertext = ciphertext.copyOf(),
                        mediaBlobId = cleanMediaId,
                        ttlSeconds = clampedTtl,
                        silent = true,
                        recipients = deduped.value,
                    )
                )
        }
    }

    private fun deduplicateTargets(
        rawTargets: List<BroadcastRecipientWireTarget>,
        actorId: String,
        actorDeviceId: String,
    ): BroadcastCodecResult<List<BroadcastRecipientWireTarget>> {
        if (rawTargets.isEmpty()) return BroadcastCodecResult.Err("recipients_required")
        if (rawTargets.size > BroadcastsPolicy.MAX_RECIPIENTS * 2) {
            return BroadcastCodecResult.Err("too_many_recipients")
        }
        val byDevice = LinkedHashMap<String, BroadcastRecipientWireTarget>()
        for (target in rawTargets) {
            val cleanUid =
                parseCanonicalUuid(target.recipientId)?.toString()
                    ?: return BroadcastCodecResult.Err("invalid_recipient_uuid")
            val cleanDid =
                parseCanonicalUuid(target.recipientDeviceId)?.toString()
                    ?: return BroadcastCodecResult.Err("invalid_recipient_uuid")
            if (cleanUid == actorId || cleanDid == actorDeviceId) {
                return BroadcastCodecResult.Err("self_broadcast_not_allowed")
            }
            val header = target.sealedHeader
            if (
                header != null &&
                    header.size !in
                        BroadcastsPolicy.MIN_SEALED_HEADER_BYTES..BroadcastsPolicy
                                .MAX_SEALED_HEADER_BYTES
            ) {
                return BroadcastCodecResult.Err("invalid_sealed_header_size")
            }
            val normalized = BroadcastRecipientWireTarget(cleanUid, cleanDid, header?.copyOf())
            val prev = byDevice[cleanDid]
            if (prev != null) {
                if (prev != normalized) {
                    return BroadcastCodecResult.Err("duplicate_recipient_conflict")
                }
                continue
            }
            byDevice[cleanDid] = normalized
        }
        val deduped = byDevice.values.toList()
        val distinctUsers = deduped.mapTo(HashSet()) { it.recipientId }
        if (
            deduped.size > BroadcastsPolicy.MAX_RECIPIENTS ||
                distinctUsers.size > BroadcastsPolicy.MAX_RECIPIENTS
        ) {
            return BroadcastCodecResult.Err("too_many_recipients")
        }
        return BroadcastCodecResult.Ok(deduped)
    }

    fun encodeSendRequestJson(request: BroadcastSendRequest): String {
        val recArr =
            request.recipients.map { target ->
                BroadcastJson.ObjVal(
                    mapOf(
                        "recipient_id" to BroadcastJson.StrVal(target.recipientId),
                        "recipient_device_id" to BroadcastJson.StrVal(target.recipientDeviceId),
                        "sealed_header" to
                            (target.sealedHeader?.let {
                                BroadcastJson.StrVal(BroadcastsPolicy.encodeBase64(it))
                            } ?: BroadcastJson.Null),
                    )
                )
            }
        return BroadcastJson.ObjVal(
                mapOf(
                    "broadcast_id" to BroadcastJson.StrVal(request.broadcastId),
                    "distribution_id" to
                        (request.distributionId?.let(BroadcastJson::StrVal) ?: BroadcastJson.Null),
                    "circle_slot" to
                        (request.circleSlot?.let { BroadcastJson.IntVal(it.toLong()) }
                            ?: BroadcastJson.Null),
                    "kind" to (request.kind?.let(BroadcastJson::StrVal) ?: BroadcastJson.Null),
                    "ciphertext" to
                        BroadcastJson.StrVal(BroadcastsPolicy.encodeBase64(request.ciphertext)),
                    "media_blob_id" to
                        (request.mediaBlobId?.let(BroadcastJson::StrVal) ?: BroadcastJson.Null),
                    "ttl_seconds" to BroadcastJson.IntVal(request.ttlSeconds.toLong()),
                    "silent" to BroadcastJson.BoolVal(true),
                    "recipients" to BroadcastJson.ArrVal(recArr),
                )
            )
            .toCanonicalJson()
    }

    fun decodeSendRequestJson(
        rawJson: String,
        actorId: String,
        actorDeviceId: String,
    ): BroadcastCodecResult<BroadcastSendRequest> {
        val obj =
            BroadcastJson.parse(rawJson) as? BroadcastJson.ObjVal
                ?: return BroadcastCodecResult.Err("malformed_json")
        checkAllowedKeys(obj, SEND_KEYS)?.let {
            return BroadcastCodecResult.Err(it)
        }
        val bidBox =
            when (
                val r =
                    resolveOptionalAliasString(
                        obj,
                        "broadcast_id",
                        "id",
                        "ambiguous_broadcast_id",
                        "invalid_broadcast_id",
                    )
            ) {
                is BroadcastCodecResult.Err -> return r
                is BroadcastCodecResult.Ok -> r.value
            }
        val bidValue = bidBox ?: return BroadcastCodecResult.Err("invalid_broadcast_id")
        val distOpt = decodeNullableString(obj, "distribution_id", "invalid_distribution_id")
        if (distOpt is BroadcastCodecResult.Err) return distOpt
        val slotOpt = decodeNullableStrictInt(obj, "circle_slot", "invalid_circle_slot")
        if (slotOpt is BroadcastCodecResult.Err) return slotOpt
        val kindOpt = decodeNullableString(obj, "kind", "invalid_broadcast_kind")
        if (kindOpt is BroadcastCodecResult.Err) return kindOpt
        val mediaOpt = decodeNullableString(obj, "media_blob_id", "invalid_media_blob_id")
        if (mediaOpt is BroadcastCodecResult.Err) return mediaOpt
        val ctRaw =
            obj.entries["ciphertext"]?.strictString()
                ?: return BroadcastCodecResult.Err("invalid_ciphertext")
        val ctBytes =
            BroadcastsPolicy.decodeStrictBase64(ctRaw)
                ?: return BroadcastCodecResult.Err("invalid_ciphertext")
        val ttl =
            if ("ttl_seconds" in obj.entries) {
                obj.entries["ttl_seconds"]?.strictInt()
                    ?: return BroadcastCodecResult.Err("invalid_broadcast_ttl")
            } else {
                BroadcastsPolicy.DEFAULT_TTL_SECONDS
            }
        val silent =
            if ("silent" in obj.entries) {
                obj.entries["silent"]?.strictBool()
                    ?: return BroadcastCodecResult.Err("invalid_silent_flag")
            } else {
                true
            }
        val recArr =
            (obj.entries["recipients"] as? BroadcastJson.ArrVal)?.items
                ?: return BroadcastCodecResult.Err("recipients_required")
        val parsedTargets =
            when (val r = parseRecipientTargets(recArr)) {
                is BroadcastCodecResult.Err -> return r
                is BroadcastCodecResult.Ok -> r.value
            }
        return validateAndBuildSendRequest(
            broadcastId = bidValue,
            ciphertext = ctBytes,
            recipients = parsedTargets,
            actorId = actorId,
            actorDeviceId = actorDeviceId,
            distributionId = (distOpt as BroadcastCodecResult.Ok).value,
            circleSlot = (slotOpt as BroadcastCodecResult.Ok).value,
            kind = (kindOpt as BroadcastCodecResult.Ok).value,
            mediaBlobId = (mediaOpt as BroadcastCodecResult.Ok).value,
            ttlSeconds = ttl,
            silent = silent,
        )
    }

    private fun parseRecipientTargets(
        items: List<BroadcastJson>
    ): BroadcastCodecResult<List<BroadcastRecipientWireTarget>> {
        if (items.isEmpty()) return BroadcastCodecResult.Err("recipients_required")
        if (items.size > BroadcastsPolicy.MAX_RECIPIENTS * 2) {
            return BroadcastCodecResult.Err("too_many_recipients")
        }
        val out = ArrayList<BroadcastRecipientWireTarget>(items.size)
        for (item in items) {
            val recObj =
                item as? BroadcastJson.ObjVal
                    ?: return BroadcastCodecResult.Err("invalid_recipient_entry")
            checkAllowedKeys(recObj, RECIPIENT_KEYS)?.let {
                return BroadcastCodecResult.Err(it)
            }
            val uid =
                recObj.entries["recipient_id"]?.strictString()
                    ?: return BroadcastCodecResult.Err("invalid_recipient_uuid")
            val did =
                when (
                    val r =
                        resolveOptionalAliasString(
                            recObj,
                            "recipient_device_id",
                            "device_id",
                            "ambiguous_device_id",
                            "invalid_recipient_uuid",
                        )
                ) {
                    is BroadcastCodecResult.Err -> return r
                    is BroadcastCodecResult.Ok ->
                        r.value ?: return BroadcastCodecResult.Err("invalid_recipient_uuid")
                }
            val shOpt = decodeNullableString(recObj, "sealed_header", "invalid_sealed_header")
            if (shOpt is BroadcastCodecResult.Err) return shOpt
            val shStr = (shOpt as BroadcastCodecResult.Ok).value
            val shBytes =
                if (shStr != null) {
                    BroadcastsPolicy.decodeStrictBase64(shStr)
                        ?: return BroadcastCodecResult.Err("invalid_sealed_header")
                } else {
                    null
                }
            out.add(BroadcastRecipientWireTarget(uid, did, shBytes))
        }
        return BroadcastCodecResult.Ok(out)
    }

    fun decodeSendReceiptJson(rawJson: String): BroadcastCodecResult<BroadcastSendReceipt> {
        val obj =
            BroadcastJson.parse(rawJson) as? BroadcastJson.ObjVal
                ?: return BroadcastCodecResult.Err("malformed_json")
        checkAllowedKeys(obj, RECEIPT_KEYS)?.let {
            return BroadcastCodecResult.Err(it)
        }
        val bidRaw =
            obj.entries["broadcast_id"]?.strictString()
                ?: return BroadcastCodecResult.Err("invalid_broadcast_id")
        val bid =
            parseCanonicalUuid(bidRaw)?.toString()
                ?: return BroadcastCodecResult.Err("invalid_broadcast_id")
        val delivered =
            obj.entries["delivered_count"]?.strictInt()?.takeIf { it >= 0 }
                ?: return BroadcastCodecResult.Err("invalid_delivered_count")
        val expIso =
            obj.entries["expires_at"]?.strictString()
                ?: return BroadcastCodecResult.Err("invalid_expires_at")
        val expMs =
            BroadcastsPolicy.parseIsoTimestampMs(expIso)
                ?: return BroadcastCodecResult.Err("invalid_expires_at")
        val silent =
            obj.entries["silent"]?.strictBool()
                ?: return BroadcastCodecResult.Err("invalid_silent_flag")
        if (!silent) return BroadcastCodecResult.Err("broadcast_must_be_silent")
        return BroadcastCodecResult.Ok(BroadcastSendReceipt(bid, delivered, expIso, expMs, true))
    }

    fun validateFetchQuery(
        limit: Int = BroadcastsPolicy.DEFAULT_FETCH_LIMIT,
        after: String? = null,
    ): BroadcastCodecResult<Pair<Int, String?>> {
        if (limit !in 1..BroadcastsPolicy.MAX_FETCH_LIMIT) {
            return BroadcastCodecResult.Err("invalid_broadcast_limit")
        }
        if (after != null && (after.isEmpty() || after.length > BroadcastsPolicy.MAX_CURSOR_LEN)) {
            return BroadcastCodecResult.Err("invalid_broadcast_cursor")
        }
        return BroadcastCodecResult.Ok(limit to after)
    }

    fun decodeFetchResponseJson(rawJson: String): BroadcastCodecResult<BroadcastFetchResponse> {
        val obj =
            BroadcastJson.parse(rawJson) as? BroadcastJson.ObjVal
                ?: return BroadcastCodecResult.Err("malformed_json")
        checkAllowedKeys(obj, FETCH_KEYS)?.let {
            return BroadcastCodecResult.Err(it)
        }
        val itemsArr =
            (obj.entries["broadcasts"] as? BroadcastJson.ArrVal)?.items
                ?: return BroadcastCodecResult.Err("invalid_broadcasts_list")
        if (itemsArr.size > BroadcastsPolicy.MAX_FETCH_LIMIT) {
            return BroadcastCodecResult.Err("invalid_broadcast_limit")
        }
        val hasMore =
            obj.entries["has_more"]?.strictBool()
                ?: return BroadcastCodecResult.Err("invalid_has_more")
        val cursorRes = decodeNullableString(obj, "next_cursor", "invalid_broadcast_cursor")
        if (cursorRes is BroadcastCodecResult.Err) return cursorRes
        val nextCursor = (cursorRes as BroadcastCodecResult.Ok).value
        if (
            nextCursor != null &&
                (nextCursor.isEmpty() || nextCursor.length > BroadcastsPolicy.MAX_CURSOR_LEN)
        ) {
            return BroadcastCodecResult.Err("invalid_broadcast_cursor")
        }
        val parsedItems = ArrayList<BroadcastWireItem>(itemsArr.size)
        for (rawItem in itemsArr) {
            when (val r = decodeWireItem(rawItem)) {
                is BroadcastCodecResult.Err -> return r
                is BroadcastCodecResult.Ok -> parsedItems.add(r.value)
            }
        }
        return BroadcastCodecResult.Ok(BroadcastFetchResponse(parsedItems, hasMore, nextCursor))
    }

    private fun decodeWirePayloads(
        obj: BroadcastJson.ObjVal
    ): BroadcastCodecResult<Pair<ByteArray, ByteArray?>> {
        val ctBytes =
            obj.entries["ciphertext"]?.strictString()?.let(BroadcastsPolicy::decodeStrictBase64)
                ?: return BroadcastCodecResult.Err("invalid_ciphertext")
        if (ctBytes.size < BroadcastsPolicy.MIN_CIPHERTEXT_BYTES) {
            return BroadcastCodecResult.Err("invalid_ciphertext_size")
        }
        if (ctBytes.size > BroadcastsPolicy.MAX_CIPHERTEXT_BYTES) {
            return BroadcastCodecResult.Err("broadcast_payload_too_large")
        }
        val shRes = decodeNullableString(obj, "sealed_header", "invalid_sealed_header")
        if (shRes is BroadcastCodecResult.Err) return shRes
        val shStr = (shRes as BroadcastCodecResult.Ok).value
        val shBytes =
            if (shStr != null) {
                BroadcastsPolicy.decodeStrictBase64(shStr)
                    ?: return BroadcastCodecResult.Err("invalid_sealed_header")
            } else {
                null
            }
        if (
            shBytes != null &&
                shBytes.size !in
                    BroadcastsPolicy.MIN_SEALED_HEADER_BYTES..BroadcastsPolicy
                            .MAX_SEALED_HEADER_BYTES
        ) {
            return BroadcastCodecResult.Err("invalid_sealed_header_size")
        }
        return BroadcastCodecResult.Ok(ctBytes to shBytes)
    }

    private fun decodeWireItem(raw: BroadcastJson): BroadcastCodecResult<BroadcastWireItem> {
        val obj =
            raw as? BroadcastJson.ObjVal
                ?: return BroadcastCodecResult.Err("invalid_broadcast_item")
        checkAllowedKeys(obj, ITEM_KEYS)?.let {
            return BroadcastCodecResult.Err(it)
        }
        val bid =
            obj.entries["broadcast_id"]?.strictString()?.let { parseCanonicalUuid(it)?.toString() }
                ?: return BroadcastCodecResult.Err("invalid_broadcast_id")
        val distHash =
            obj.entries["distribution_hash"]?.strictString()?.takeIf {
                BroadcastsPolicy.isValidSha256Hex(it)
            } ?: return BroadcastCodecResult.Err("invalid_distribution_hash")
        val slot =
            when (val r = decodeNullableStrictInt(obj, "circle_slot", "invalid_circle_slot")) {
                is BroadcastCodecResult.Err -> return r
                is BroadcastCodecResult.Ok -> r.value
            }
        if (
            slot != null &&
                slot !in BroadcastsPolicy.MIN_CIRCLE_SLOT..BroadcastsPolicy.MAX_CIRCLE_SLOT
        ) {
            return BroadcastCodecResult.Err("invalid_circle_slot")
        }
        val kind =
            when (val r = decodeNullableString(obj, "kind", "invalid_broadcast_kind")) {
                is BroadcastCodecResult.Err -> return r
                is BroadcastCodecResult.Ok -> r.value
            }
        if (kind != null && !BroadcastsPolicy.isValidKindSlug(kind)) {
            return BroadcastCodecResult.Err("invalid_broadcast_kind")
        }
        val (ctBytes, shBytes) =
            when (val p = decodeWirePayloads(obj)) {
                is BroadcastCodecResult.Err -> return p
                is BroadcastCodecResult.Ok -> p.value
            }
        val mediaRaw =
            when (val r = decodeNullableString(obj, "media_blob_id", "invalid_media_blob_id")) {
                is BroadcastCodecResult.Err -> return r
                is BroadcastCodecResult.Ok -> r.value
            }
        val mediaId =
            if (mediaRaw != null) {
                parseCanonicalUuid(mediaRaw)?.toString()
                    ?: return BroadcastCodecResult.Err("invalid_media_blob_id")
            } else {
                null
            }
        val silent =
            obj.entries["silent"]?.strictBool()
                ?: return BroadcastCodecResult.Err("invalid_silent_flag")
        if (!silent) return BroadcastCodecResult.Err("broadcast_must_be_silent")
        return decodeWireItemTimestamps(obj, bid, distHash, slot, kind, ctBytes, shBytes, mediaId)
    }

    private fun decodeWireItemTimestamps(
        obj: BroadcastJson.ObjVal,
        bid: String,
        distHash: String,
        slot: Int?,
        kind: String?,
        ctBytes: ByteArray,
        shBytes: ByteArray?,
        mediaId: String?,
    ): BroadcastCodecResult<BroadcastWireItem> {
        val createdIso =
            obj.entries["created_at"]?.strictString()
                ?: return BroadcastCodecResult.Err("invalid_created_at")
        val createdMs =
            BroadcastsPolicy.parseIsoTimestampMs(createdIso)
                ?: return BroadcastCodecResult.Err("invalid_created_at")
        val expiresIso =
            obj.entries["expires_at"]?.strictString()
                ?: return BroadcastCodecResult.Err("invalid_expires_at")
        val expiresMs =
            BroadcastsPolicy.parseIsoTimestampMs(expiresIso)
                ?: return BroadcastCodecResult.Err("invalid_expires_at")
        if (expiresMs <= createdMs) return BroadcastCodecResult.Err("invalid_expires_at")
        return BroadcastCodecResult.Ok(
            BroadcastWireItem(
                broadcastId = bid,
                distributionHash = distHash,
                circleSlot = slot,
                kind = kind,
                ciphertext = ctBytes,
                sealedHeader = shBytes,
                mediaBlobId = mediaId,
                silent = true,
                createdAtIso = createdIso,
                createdAtMs = createdMs,
                expiresAtIso = expiresIso,
                expiresAtMs = expiresMs,
            )
        )
    }

    fun validateAndBuildAckRequest(
        broadcastIds: List<String>? = null,
        singleBroadcastId: String? = null,
    ): BroadcastCodecResult<BroadcastAckRequest> {
        if (broadcastIds == null && singleBroadcastId == null) {
            return BroadcastCodecResult.Err("broadcast_ids_required")
        }
        if (broadcastIds != null && singleBroadcastId != null) {
            return BroadcastCodecResult.Err("ambiguous_broadcast_ids")
        }
        val rawList = broadcastIds ?: listOf(singleBroadcastId!!)
        if (rawList.isEmpty() || rawList.size > BroadcastsPolicy.MAX_ACK_BATCH) {
            return BroadcastCodecResult.Err("invalid_ack_batch")
        }
        val deduped = LinkedHashSet<String>(rawList.size)
        for (raw in rawList) {
            val clean =
                parseCanonicalUuid(raw)?.toString()
                    ?: return BroadcastCodecResult.Err("invalid_broadcast_id")
            deduped.add(clean)
        }
        if (deduped.isEmpty() || deduped.size > BroadcastsPolicy.MAX_ACK_BATCH) {
            return BroadcastCodecResult.Err("invalid_ack_batch")
        }
        return BroadcastCodecResult.Ok(BroadcastAckRequest(deduped.toList()))
    }

    fun encodeAckRequestJson(request: BroadcastAckRequest): String =
        BroadcastJson.ObjVal(
                mapOf(
                    "broadcast_ids" to
                        BroadcastJson.ArrVal(request.broadcastIds.map(BroadcastJson::StrVal))
                )
            )
            .toCanonicalJson()

    fun decodeAckRequestJson(rawJson: String): BroadcastCodecResult<BroadcastAckRequest> {
        val obj =
            BroadcastJson.parse(rawJson) as? BroadcastJson.ObjVal
                ?: return BroadcastCodecResult.Err("malformed_json")
        checkAllowedKeys(obj, ACK_REQ_KEYS)?.let {
            return BroadcastCodecResult.Err(it)
        }
        val hasPlural =
            "broadcast_ids" in obj.entries && obj.entries["broadcast_ids"] != BroadcastJson.Null
        val hasAlias = "ids" in obj.entries && obj.entries["ids"] != BroadcastJson.Null
        val hasSingle =
            "broadcast_id" in obj.entries && obj.entries["broadcast_id"] != BroadcastJson.Null
        if (hasPlural && hasAlias) return BroadcastCodecResult.Err("ambiguous_broadcast_ids")
        if ((hasPlural || hasAlias) && hasSingle) {
            return BroadcastCodecResult.Err("ambiguous_broadcast_ids")
        }
        if (!hasPlural && !hasAlias && !hasSingle) {
            return BroadcastCodecResult.Err("broadcast_ids_required")
        }
        if (hasSingle) {
            val single =
                obj.entries["broadcast_id"]?.strictString()
                    ?: return BroadcastCodecResult.Err("invalid_broadcast_id")
            return validateAndBuildAckRequest(singleBroadcastId = single)
        }
        val arrKey = if (hasPlural) "broadcast_ids" else "ids"
        val arr =
            (obj.entries[arrKey] as? BroadcastJson.ArrVal)?.items
                ?: return BroadcastCodecResult.Err("invalid_ack_batch")
        if (arr.isEmpty() || arr.size > BroadcastsPolicy.MAX_ACK_BATCH) {
            return BroadcastCodecResult.Err("invalid_ack_batch")
        }
        val ids = ArrayList<String>(arr.size)
        for (item in arr) {
            val s = item.strictString() ?: return BroadcastCodecResult.Err("invalid_broadcast_id")
            ids.add(s)
        }
        return validateAndBuildAckRequest(broadcastIds = ids)
    }

    fun decodeAckResponseJson(rawJson: String): BroadcastCodecResult<BroadcastAckResponse> {
        val obj =
            BroadcastJson.parse(rawJson) as? BroadcastJson.ObjVal
                ?: return BroadcastCodecResult.Err("malformed_json")
        checkAllowedKeys(obj, ACK_RES_KEYS)?.let {
            return BroadcastCodecResult.Err(it)
        }
        val count =
            obj.entries["acknowledged_count"]?.strictInt()?.takeIf { it >= 0 }
                ?: return BroadcastCodecResult.Err("invalid_acknowledged_count")
        val arr =
            (obj.entries["acknowledged_ids"] as? BroadcastJson.ArrVal)?.items
                ?: return BroadcastCodecResult.Err("invalid_acknowledged_ids")
        val ids = ArrayList<String>(arr.size)
        for (item in arr) {
            val raw = item.strictString() ?: return BroadcastCodecResult.Err("invalid_broadcast_id")
            val clean =
                parseCanonicalUuid(raw)?.toString()
                    ?: return BroadcastCodecResult.Err("invalid_broadcast_id")
            ids.add(clean)
        }
        if (count != ids.size) return BroadcastCodecResult.Err("acknowledged_count_mismatch")
        return BroadcastCodecResult.Ok(BroadcastAckResponse(count, ids))
    }

    private fun resolveOptionalAliasString(
        obj: BroadcastJson.ObjVal,
        primaryKey: String,
        aliasKey: String,
        conflictError: String,
        typeError: String,
    ): BroadcastCodecResult<String?> {
        val hasPrimary = primaryKey in obj.entries && obj.entries[primaryKey] != BroadcastJson.Null
        val hasAlias = aliasKey in obj.entries && obj.entries[aliasKey] != BroadcastJson.Null
        if (!hasPrimary && !hasAlias) return BroadcastCodecResult.Ok(null)
        val pVal =
            if (hasPrimary) {
                obj.entries[primaryKey]?.strictString()
                    ?: return BroadcastCodecResult.Err(typeError)
            } else {
                null
            }
        val aVal =
            if (hasAlias) {
                obj.entries[aliasKey]?.strictString() ?: return BroadcastCodecResult.Err(typeError)
            } else {
                null
            }
        if (pVal != null && aVal != null && pVal != aVal) {
            return BroadcastCodecResult.Err(conflictError)
        }
        return BroadcastCodecResult.Ok(pVal ?: aVal)
    }

    private fun decodeNullableString(
        obj: BroadcastJson.ObjVal,
        key: String,
        errorCode: String,
    ): BroadcastCodecResult<String?> {
        val v = obj.entries[key] ?: return BroadcastCodecResult.Ok(null)
        if (v is BroadcastJson.Null) return BroadcastCodecResult.Ok(null)
        val s = v.strictString() ?: return BroadcastCodecResult.Err(errorCode)
        return BroadcastCodecResult.Ok(s)
    }

    private fun decodeNullableStrictInt(
        obj: BroadcastJson.ObjVal,
        key: String,
        errorCode: String,
    ): BroadcastCodecResult<Int?> {
        val v = obj.entries[key] ?: return BroadcastCodecResult.Ok(null)
        if (v is BroadcastJson.Null) return BroadcastCodecResult.Ok(null)
        val n = v.strictInt() ?: return BroadcastCodecResult.Err(errorCode)
        return BroadcastCodecResult.Ok(n)
    }
}
