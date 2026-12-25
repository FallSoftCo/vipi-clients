import Foundation

/// Single device target in `POST /v1/broadcasts`.
public struct BroadcastRecipientWireTarget: Equatable, Hashable, Sendable {
    public let recipientId: String
    public let recipientDeviceId: String
    public let sealedHeader: Data?

    public init(recipientId: String, recipientDeviceId: String, sealedHeader: Data? = nil) {
        self.recipientId = recipientId
        self.recipientDeviceId = recipientDeviceId
        self.sealedHeader = sealedHeader
    }
}

/// Validated `POST /v1/broadcasts` request with deduplicated recipients and clamped TTL.
public struct BroadcastSendRequest: Equatable, Hashable, Sendable {
    public let broadcastId: String
    public let distributionId: String?
    public let circleSlot: Int?
    public let kind: String?
    public let ciphertext: Data
    public let mediaBlobId: String?
    public let ttlSeconds: Int
    public let silent: Bool
    public let recipients: [BroadcastRecipientWireTarget]

    public var computedDistributionHash: String {
        BroadcastsPolicy.distributionHash(distributionId: distributionId, circleSlot: circleSlot)
    }

    public init(
        broadcastId: String,
        distributionId: String?,
        circleSlot: Int?,
        kind: String?,
        ciphertext: Data,
        mediaBlobId: String?,
        ttlSeconds: Int,
        silent: Bool,
        recipients: [BroadcastRecipientWireTarget]
    ) {
        self.broadcastId = broadcastId
        self.distributionId = distributionId
        self.circleSlot = circleSlot
        self.kind = kind
        self.ciphertext = ciphertext
        self.mediaBlobId = mediaBlobId
        self.ttlSeconds = ttlSeconds
        self.silent = silent
        self.recipients = recipients
    }
}

/// Validated `POST /v1/broadcasts` server receipt.
public struct BroadcastSendReceipt: Equatable, Hashable, Sendable {
    public let broadcastId: String
    public let deliveredCount: Int
    public let expiresAtIso: String
    public let expiresAtMs: Int64
    public let silent: Bool

    public init(
        broadcastId: String,
        deliveredCount: Int,
        expiresAtIso: String,
        expiresAtMs: Int64,
        silent: Bool
    ) {
        self.broadcastId = broadcastId
        self.deliveredCount = deliveredCount
        self.expiresAtIso = expiresAtIso
        self.expiresAtMs = expiresAtMs
        self.silent = silent
    }
}

/// Single opaque broadcast item returned by `GET /v1/broadcasts` (zero `sender_id`).
public struct BroadcastWireItem: Equatable, Hashable, Sendable {
    public let broadcastId: String
    public let distributionHash: String
    public let circleSlot: Int?
    public let kind: String?
    public let ciphertext: Data
    public let sealedHeader: Data?
    public let mediaBlobId: String?
    public let silent: Bool
    public let createdAtIso: String
    public let createdAtMs: Int64
    public let expiresAtIso: String
    public let expiresAtMs: Int64

    public init(
        broadcastId: String,
        distributionHash: String,
        circleSlot: Int?,
        kind: String?,
        ciphertext: Data,
        sealedHeader: Data?,
        mediaBlobId: String?,
        silent: Bool,
        createdAtIso: String,
        createdAtMs: Int64,
        expiresAtIso: String,
        expiresAtMs: Int64
    ) {
        self.broadcastId = broadcastId
        self.distributionHash = distributionHash
        self.circleSlot = circleSlot
        self.kind = kind
        self.ciphertext = ciphertext
        self.sealedHeader = sealedHeader
        self.mediaBlobId = mediaBlobId
        self.silent = silent
        self.createdAtIso = createdAtIso
        self.createdAtMs = createdAtMs
        self.expiresAtIso = expiresAtIso
        self.expiresAtMs = expiresAtMs
    }
}

/// Keyset-paginated `GET /v1/broadcasts` response.
public struct BroadcastFetchResponse: Equatable, Hashable, Sendable {
    public let broadcasts: [BroadcastWireItem]
    public let hasMore: Bool
    public let nextCursor: String?

    public init(broadcasts: [BroadcastWireItem], hasMore: Bool, nextCursor: String?) {
        self.broadcasts = broadcasts
        self.hasMore = hasMore
        self.nextCursor = nextCursor
    }
}

/// Validated `POST /v1/broadcasts/ack` batch request (`1..100` deduplicated canonical UUIDs).
public struct BroadcastAckRequest: Equatable, Hashable, Sendable {
    public let broadcastIds: [String]

    public init(broadcastIds: [String]) {
        self.broadcastIds = broadcastIds
    }
}

/// Validated `POST /v1/broadcasts/ack` response.
public struct BroadcastAckResponse: Equatable, Hashable, Sendable {
    public let acknowledgedCount: Int
    public let acknowledgedIds: [String]

    public init(acknowledgedCount: Int, acknowledgedIds: [String]) {
        self.acknowledgedCount = acknowledgedCount
        self.acknowledgedIds = acknowledgedIds
    }
}

/// Strict wire codec matching `vipi-backend` (`723bb874`) `schemas.py`, `routes.py`, & `service.py`.
public enum BroadcastsWireCodec: Sendable {
    private static let sendKeys: Set<String> = [
        "broadcast_id", "id", "distribution_id", "circle_slot", "kind",
        "ciphertext", "media_blob_id", "ttl_seconds", "silent", "recipients"
    ]
    private static let recipientKeys: Set<String> = [
        "recipient_id", "recipient_device_id", "device_id", "sealed_header"
    ]
    private static let receiptKeys: Set<String> = [
        "broadcast_id", "delivered_count", "expires_at", "silent"
    ]
    private static let itemKeys: Set<String> = [
        "broadcast_id", "distribution_hash", "circle_slot", "kind",
        "ciphertext", "sealed_header", "media_blob_id", "silent",
        "created_at", "expires_at"
    ]
    private static let fetchKeys: Set<String> = ["broadcasts", "has_more", "next_cursor"]
    private static let ackReqKeys: Set<String> = ["broadcast_ids", "ids", "broadcast_id"]
    private static let ackResKeys: Set<String> = ["acknowledged_count", "acknowledged_ids"]

    private static func checkAllowedKeys(
        _ entries: [String: BroadcastJson],
        allowed: Set<String>
    ) -> String? {
        for key in entries.keys {
            if BroadcastsPolicy.isSenderLeakKey(key) { return "forbidden_sender_metadata" }
            if !allowed.contains(key) { return "unexpected_wire_field" }
        }
        return nil
    }

    public static func validateAndBuildSendRequest(
        broadcastId: String,
        ciphertext: Data,
        recipients: [BroadcastRecipientWireTarget],
        actorId: String,
        actorDeviceId: String,
        distributionId: String? = nil,
        circleSlot: Int? = nil,
        kind: String? = nil,
        mediaBlobId: String? = nil,
        ttlSeconds: Int = BroadcastsPolicy.defaultTtlSeconds,
        silent: Bool = true
    ) -> BroadcastCodecResult<BroadcastSendRequest> {
        guard let cleanActor = BroadcastsPolicy.canonicalUuid(actorId) else {
            return .err("invalid_actor_id")
        }
        guard let cleanActorDevice = BroadcastsPolicy.canonicalUuid(actorDeviceId) else {
            return .err("invalid_actor_device_id")
        }
        guard let cleanBid = BroadcastsPolicy.canonicalUuid(broadcastId) else {
            return .err("invalid_broadcast_id")
        }
        if !silent { return .err("broadcast_must_be_silent") }
        if let distributionId, !BroadcastsPolicy.isValidDistributionId(distributionId) {
            return .err("invalid_distribution_id")
        }
        if let circleSlot,
            circleSlot < BroadcastsPolicy.minCircleSlot
                || circleSlot > BroadcastsPolicy.maxCircleSlot
        {
            return .err("invalid_circle_slot")
        }
        if let kind, !BroadcastsPolicy.isValidKindSlug(kind) {
            return .err("invalid_broadcast_kind")
        }
        let cleanMediaId: String?
        if let mediaBlobId {
            guard let parsed = BroadcastsPolicy.canonicalUuid(mediaBlobId) else {
                return .err("invalid_media_blob_id")
            }
            cleanMediaId = parsed
        } else {
            cleanMediaId = nil
        }
        if ciphertext.count < BroadcastsPolicy.minCiphertextBytes {
            return .err("invalid_ciphertext_size")
        }
        if ciphertext.count > BroadcastsPolicy.maxCiphertextBytes {
            return .err("broadcast_payload_too_large")
        }
        guard let clampedTtl = BroadcastsPolicy.clampTtlSeconds(ttlSeconds) else {
            return .err("invalid_broadcast_ttl")
        }
        switch deduplicateTargets(recipients, actorId: cleanActor, actorDeviceId: cleanActorDevice)
        {
        case .err(let code):
            return .err(code)
        case .ok(let deduped):
            return .ok(
                BroadcastSendRequest(
                    broadcastId: cleanBid,
                    distributionId: distributionId,
                    circleSlot: circleSlot,
                    kind: kind,
                    ciphertext: ciphertext,
                    mediaBlobId: cleanMediaId,
                    ttlSeconds: clampedTtl,
                    silent: true,
                    recipients: deduped
                )
            )
        }
    }

    private static func deduplicateTargets(
        _ rawTargets: [BroadcastRecipientWireTarget],
        actorId: String,
        actorDeviceId: String
    ) -> BroadcastCodecResult<[BroadcastRecipientWireTarget]> {
        if rawTargets.isEmpty { return .err("recipients_required") }
        if rawTargets.count > BroadcastsPolicy.maxRecipients * 2 {
            return .err("too_many_recipients")
        }
        var orderedDevices: [String] = []
        var byDevice: [String: BroadcastRecipientWireTarget] = [:]
        for target in rawTargets {
            guard let cleanUid = BroadcastsPolicy.canonicalUuid(target.recipientId),
                let cleanDid = BroadcastsPolicy.canonicalUuid(target.recipientDeviceId)
            else {
                return .err("invalid_recipient_uuid")
            }
            if cleanUid == actorId || cleanDid == actorDeviceId {
                return .err("self_broadcast_not_allowed")
            }
            if let header = target.sealedHeader,
                header.count < BroadcastsPolicy.minSealedHeaderBytes
                    || header.count > BroadcastsPolicy.maxSealedHeaderBytes
            {
                return .err("invalid_sealed_header_size")
            }
            let normalized = BroadcastRecipientWireTarget(
                recipientId: cleanUid,
                recipientDeviceId: cleanDid,
                sealedHeader: target.sealedHeader
            )
            if let prev = byDevice[cleanDid] {
                if prev != normalized { return .err("duplicate_recipient_conflict") }
                continue
            }
            orderedDevices.append(cleanDid)
            byDevice[cleanDid] = normalized
        }
        let deduped = orderedDevices.compactMap { byDevice[$0] }
        let distinctUsers = Set(deduped.map(\.recipientId))
        if deduped.count > BroadcastsPolicy.maxRecipients
            || distinctUsers.count > BroadcastsPolicy.maxRecipients
        {
            return .err("too_many_recipients")
        }
        return .ok(deduped)
    }

    public static func encodeSendRequestJson(_ request: BroadcastSendRequest) -> String {
        let recArr: [BroadcastJson] = request.recipients.map { target in
            .objVal([
                "recipient_id": .strVal(target.recipientId),
                "recipient_device_id": .strVal(target.recipientDeviceId),
                "sealed_header": target.sealedHeader.map {
                    .strVal(BroadcastsPolicy.encodeBase64($0))
                } ?? .null
            ])
        }
        return BroadcastJson.objVal([
            "broadcast_id": .strVal(request.broadcastId),
            "distribution_id": request.distributionId.map(BroadcastJson.strVal) ?? .null,
            "circle_slot": request.circleSlot.map { .intVal(Int64($0)) } ?? .null,
            "kind": request.kind.map(BroadcastJson.strVal) ?? .null,
            "ciphertext": .strVal(BroadcastsPolicy.encodeBase64(request.ciphertext)),
            "media_blob_id": request.mediaBlobId.map(BroadcastJson.strVal) ?? .null,
            "ttl_seconds": .intVal(Int64(request.ttlSeconds)),
            "silent": .boolVal(true),
            "recipients": .arrVal(recArr)
        ]).toCanonicalJson()
    }

    public static func decodeSendRequestJson(
        _ rawJson: String,
        actorId: String,
        actorDeviceId: String
    ) -> BroadcastCodecResult<BroadcastSendRequest> {
        guard case .objVal(let entries) = BroadcastJson.parse(rawJson) else {
            return .err("malformed_json")
        }
        if let err = checkAllowedKeys(entries, allowed: sendKeys) { return .err(err) }
        let bidValue: String
        switch resolveOptionalAliasString(
            entries,
            primaryKey: "broadcast_id",
            aliasKey: "id",
            conflictError: "ambiguous_broadcast_id",
            typeError: "invalid_broadcast_id"
        ) {
        case .err(let code): return .err(code)
        case .ok(let v):
            guard let v else { return .err("invalid_broadcast_id") }
            bidValue = v
        }
        guard
            case .ok(let distId) = decodeNullableString(
                entries, key: "distribution_id", errorCode: "invalid_distribution_id"
            )
        else {
            return .err("invalid_distribution_id")
        }
        guard
            case .ok(let slot) = decodeNullableStrictInt(
                entries, key: "circle_slot", errorCode: "invalid_circle_slot"
            )
        else {
            return .err("invalid_circle_slot")
        }
        guard
            case .ok(let kind) = decodeNullableString(
                entries, key: "kind", errorCode: "invalid_broadcast_kind"
            )
        else {
            return .err("invalid_broadcast_kind")
        }
        guard
            case .ok(let mediaId) = decodeNullableString(
                entries, key: "media_blob_id", errorCode: "invalid_media_blob_id"
            )
        else {
            return .err("invalid_media_blob_id")
        }
        return finishDecodeSendRequest(
            entries: entries,
            bidValue: bidValue,
            distId: distId,
            slot: slot,
            kind: kind,
            mediaId: mediaId,
            actorId: actorId,
            actorDeviceId: actorDeviceId
        )
    }

    private static func finishDecodeSendRequest(
        entries: [String: BroadcastJson],
        bidValue: String,
        distId: String?,
        slot: Int?,
        kind: String?,
        mediaId: String?,
        actorId: String,
        actorDeviceId: String
    ) -> BroadcastCodecResult<BroadcastSendRequest> {
        guard let ctRaw = entries["ciphertext"]?.strictString(),
            let ctBytes = BroadcastsPolicy.decodeStrictBase64(ctRaw)
        else {
            return .err("invalid_ciphertext")
        }
        let ttl: Int
        if let rawTtl = entries["ttl_seconds"] {
            guard let parsed = rawTtl.strictInt() else { return .err("invalid_broadcast_ttl") }
            ttl = parsed
        } else {
            ttl = BroadcastsPolicy.defaultTtlSeconds
        }
        let silent: Bool
        if let rawSilent = entries["silent"] {
            guard let parsed = rawSilent.strictBool() else { return .err("invalid_silent_flag") }
            silent = parsed
        } else {
            silent = true
        }
        guard case .arrVal(let recItems) = entries["recipients"] else {
            return .err("recipients_required")
        }
        switch parseRecipientTargets(recItems) {
        case .err(let code):
            return .err(code)
        case .ok(let targets):
            return validateAndBuildSendRequest(
                broadcastId: bidValue,
                ciphertext: ctBytes,
                recipients: targets,
                actorId: actorId,
                actorDeviceId: actorDeviceId,
                distributionId: distId,
                circleSlot: slot,
                kind: kind,
                mediaBlobId: mediaId,
                ttlSeconds: ttl,
                silent: silent
            )
        }
    }

    private static func parseRecipientTargets(
        _ items: [BroadcastJson]
    ) -> BroadcastCodecResult<[BroadcastRecipientWireTarget]> {
        if items.isEmpty { return .err("recipients_required") }
        if items.count > BroadcastsPolicy.maxRecipients * 2 {
            return .err("too_many_recipients")
        }
        var out: [BroadcastRecipientWireTarget] = []
        out.reserveCapacity(items.count)
        for item in items {
            guard case .objVal(let recEntries) = item else {
                return .err("invalid_recipient_entry")
            }
            if let err = checkAllowedKeys(recEntries, allowed: recipientKeys) { return .err(err) }
            guard let uid = recEntries["recipient_id"]?.strictString() else {
                return .err("invalid_recipient_uuid")
            }
            let did: String
            switch resolveOptionalAliasString(
                recEntries,
                primaryKey: "recipient_device_id",
                aliasKey: "device_id",
                conflictError: "ambiguous_device_id",
                typeError: "invalid_recipient_uuid"
            ) {
            case .err(let code): return .err(code)
            case .ok(let v):
                guard let v else { return .err("invalid_recipient_uuid") }
                did = v
            }
            guard
                case .ok(let shStr) = decodeNullableString(
                    recEntries, key: "sealed_header", errorCode: "invalid_sealed_header"
                )
            else {
                return .err("invalid_sealed_header")
            }
            let shData: Data?
            if let shStr {
                guard let decoded = BroadcastsPolicy.decodeStrictBase64(shStr) else {
                    return .err("invalid_sealed_header")
                }
                shData = decoded
            } else {
                shData = nil
            }
            out.append(
                BroadcastRecipientWireTarget(
                    recipientId: uid, recipientDeviceId: did, sealedHeader: shData
                )
            )
        }
        return .ok(out)
    }

    public static func decodeSendReceiptJson(
        _ rawJson: String
    ) -> BroadcastCodecResult<BroadcastSendReceipt> {
        guard case .objVal(let entries) = BroadcastJson.parse(rawJson) else {
            return .err("malformed_json")
        }
        if let err = checkAllowedKeys(entries, allowed: receiptKeys) { return .err(err) }
        guard let bid = BroadcastsPolicy.canonicalUuid(entries["broadcast_id"]?.strictString())
        else {
            return .err("invalid_broadcast_id")
        }
        guard let delivered = entries["delivered_count"]?.strictInt(), delivered >= 0 else {
            return .err("invalid_delivered_count")
        }
        guard let expIso = entries["expires_at"]?.strictString(),
            let expMs = BroadcastsPolicy.parseIsoTimestampMs(expIso)
        else {
            return .err("invalid_expires_at")
        }
        guard let silent = entries["silent"]?.strictBool() else {
            return .err("invalid_silent_flag")
        }
        if !silent { return .err("broadcast_must_be_silent") }
        return .ok(
            BroadcastSendReceipt(
                broadcastId: bid,
                deliveredCount: delivered,
                expiresAtIso: expIso,
                expiresAtMs: expMs,
                silent: true
            )
        )
    }

    public static func validateFetchQuery(
        limit: Int = BroadcastsPolicy.defaultFetchLimit,
        after: String? = nil
    ) -> BroadcastCodecResult<Int> {
        if limit < 1 || limit > BroadcastsPolicy.maxFetchLimit {
            return .err("invalid_broadcast_limit")
        }
        if let after, after.isEmpty || after.utf8.count > BroadcastsPolicy.maxCursorLen {
            return .err("invalid_broadcast_cursor")
        }
        return .ok(limit)
    }

    public static func decodeFetchResponseJson(
        _ rawJson: String
    ) -> BroadcastCodecResult<BroadcastFetchResponse> {
        guard case .objVal(let entries) = BroadcastJson.parse(rawJson) else {
            return .err("malformed_json")
        }
        if let err = checkAllowedKeys(entries, allowed: fetchKeys) { return .err(err) }
        guard case .arrVal(let itemsArr) = entries["broadcasts"] else {
            return .err("invalid_broadcasts_list")
        }
        if itemsArr.count > BroadcastsPolicy.maxFetchLimit {
            return .err("invalid_broadcast_limit")
        }
        guard let hasMore = entries["has_more"]?.strictBool() else {
            return .err("invalid_has_more")
        }
        guard
            case .ok(let nextCursor) = decodeNullableString(
                entries, key: "next_cursor", errorCode: "invalid_broadcast_cursor"
            )
        else {
            return .err("invalid_broadcast_cursor")
        }
        if let nextCursor,
            nextCursor.isEmpty || nextCursor.utf8.count > BroadcastsPolicy.maxCursorLen
        {
            return .err("invalid_broadcast_cursor")
        }
        var parsedItems: [BroadcastWireItem] = []
        parsedItems.reserveCapacity(itemsArr.count)
        for rawItem in itemsArr {
            switch decodeWireItem(rawItem) {
            case .err(let code): return .err(code)
            case .ok(let item): parsedItems.append(item)
            }
        }
        return .ok(
            BroadcastFetchResponse(
                broadcasts: parsedItems, hasMore: hasMore, nextCursor: nextCursor
            )
        )
    }

    private struct WirePayloadPair: Sendable {
        let ciphertext: Data
        let sealedHeader: Data?
    }

    private static func decodeWirePayloads(
        _ entries: [String: BroadcastJson]
    ) -> BroadcastCodecResult<WirePayloadPair> {
        guard let ctStr = entries["ciphertext"]?.strictString(),
            let ctData = BroadcastsPolicy.decodeStrictBase64(ctStr)
        else {
            return .err("invalid_ciphertext")
        }
        if ctData.count < BroadcastsPolicy.minCiphertextBytes {
            return .err("invalid_ciphertext_size")
        }
        if ctData.count > BroadcastsPolicy.maxCiphertextBytes {
            return .err("broadcast_payload_too_large")
        }
        guard
            case .ok(let shStr) = decodeNullableString(
                entries, key: "sealed_header", errorCode: "invalid_sealed_header"
            )
        else {
            return .err("invalid_sealed_header")
        }
        let shData: Data?
        if let shStr {
            guard let decoded = BroadcastsPolicy.decodeStrictBase64(shStr) else {
                return .err("invalid_sealed_header")
            }
            if decoded.count < BroadcastsPolicy.minSealedHeaderBytes
                || decoded.count > BroadcastsPolicy.maxSealedHeaderBytes
            {
                return .err("invalid_sealed_header_size")
            }
            shData = decoded
        } else {
            shData = nil
        }
        return .ok(WirePayloadPair(ciphertext: ctData, sealedHeader: shData))
    }

    private static func decodeWireItem(
        _ raw: BroadcastJson
    ) -> BroadcastCodecResult<BroadcastWireItem> {
        guard case .objVal(let entries) = raw else {
            return .err("invalid_broadcast_item")
        }
        if let err = checkAllowedKeys(entries, allowed: itemKeys) { return .err(err) }
        guard let bid = BroadcastsPolicy.canonicalUuid(entries["broadcast_id"]?.strictString())
        else {
            return .err("invalid_broadcast_id")
        }
        guard let distHash = entries["distribution_hash"]?.strictString(),
            BroadcastsPolicy.isValidSha256Hex(distHash)
        else {
            return .err("invalid_distribution_hash")
        }
        guard
            case .ok(let slot) = decodeNullableStrictInt(
                entries, key: "circle_slot", errorCode: "invalid_circle_slot"
            )
        else {
            return .err("invalid_circle_slot")
        }
        if let slot,
            slot < BroadcastsPolicy.minCircleSlot || slot > BroadcastsPolicy.maxCircleSlot
        {
            return .err("invalid_circle_slot")
        }
        guard
            case .ok(let kind) = decodeNullableString(
                entries, key: "kind", errorCode: "invalid_broadcast_kind"
            )
        else {
            return .err("invalid_broadcast_kind")
        }
        if let kind, !BroadcastsPolicy.isValidKindSlug(kind) {
            return .err("invalid_broadcast_kind")
        }
        switch decodeWirePayloads(entries) {
        case .err(let code):
            return .err(code)
        case .ok(let pair):
            return finishDecodeWireItem(
                entries: entries,
                bid: bid,
                distHash: distHash,
                slot: slot,
                kind: kind,
                pair: pair
            )
        }
    }

    private static func finishDecodeWireItem(
        entries: [String: BroadcastJson],
        bid: String,
        distHash: String,
        slot: Int?,
        kind: String?,
        pair: WirePayloadPair
    ) -> BroadcastCodecResult<BroadcastWireItem> {
        guard
            case .ok(let mediaRaw) = decodeNullableString(
                entries, key: "media_blob_id", errorCode: "invalid_media_blob_id"
            )
        else {
            return .err("invalid_media_blob_id")
        }
        let mediaId: String?
        if let mediaRaw {
            guard let parsed = BroadcastsPolicy.canonicalUuid(mediaRaw) else {
                return .err("invalid_media_blob_id")
            }
            mediaId = parsed
        } else {
            mediaId = nil
        }
        guard let silent = entries["silent"]?.strictBool() else {
            return .err("invalid_silent_flag")
        }
        if !silent { return .err("broadcast_must_be_silent") }
        guard let createdIso = entries["created_at"]?.strictString(),
            let createdMs = BroadcastsPolicy.parseIsoTimestampMs(createdIso)
        else {
            return .err("invalid_created_at")
        }
        guard let expiresIso = entries["expires_at"]?.strictString(),
            let expiresMs = BroadcastsPolicy.parseIsoTimestampMs(expiresIso),
            expiresMs > createdMs
        else {
            return .err("invalid_expires_at")
        }
        return .ok(
            BroadcastWireItem(
                broadcastId: bid,
                distributionHash: distHash,
                circleSlot: slot,
                kind: kind,
                ciphertext: pair.ciphertext,
                sealedHeader: pair.sealedHeader,
                mediaBlobId: mediaId,
                silent: true,
                createdAtIso: createdIso,
                createdAtMs: createdMs,
                expiresAtIso: expiresIso,
                expiresAtMs: expiresMs
            )
        )
    }

    public static func validateAndBuildAckRequest(
        broadcastIds: [String]? = nil,
        singleBroadcastId: String? = nil
    ) -> BroadcastCodecResult<BroadcastAckRequest> {
        if broadcastIds == nil && singleBroadcastId == nil {
            return .err("broadcast_ids_required")
        }
        if broadcastIds != nil && singleBroadcastId != nil {
            return .err("ambiguous_broadcast_ids")
        }
        let rawList = broadcastIds ?? [singleBroadcastId!]
        if rawList.isEmpty || rawList.count > BroadcastsPolicy.maxAckBatch {
            return .err("invalid_ack_batch")
        }
        var seen: Set<String> = []
        var deduped: [String] = []
        for raw in rawList {
            guard let clean = BroadcastsPolicy.canonicalUuid(raw) else {
                return .err("invalid_broadcast_id")
            }
            if seen.insert(clean).inserted {
                deduped.append(clean)
            }
        }
        return .ok(BroadcastAckRequest(broadcastIds: deduped))
    }

    public static func encodeAckRequestJson(_ request: BroadcastAckRequest) -> String {
        BroadcastJson.objVal([
            "broadcast_ids": .arrVal(request.broadcastIds.map(BroadcastJson.strVal))
        ]).toCanonicalJson()
    }

    public static func decodeAckRequestJson(
        _ rawJson: String
    ) -> BroadcastCodecResult<BroadcastAckRequest> {
        guard case .objVal(let entries) = BroadcastJson.parse(rawJson) else {
            return .err("malformed_json")
        }
        if let err = checkAllowedKeys(entries, allowed: ackReqKeys) { return .err(err) }
        let hasPlural = entries["broadcast_ids"] != nil && entries["broadcast_ids"] != .null
        let hasAlias = entries["ids"] != nil && entries["ids"] != .null
        let hasSingle = entries["broadcast_id"] != nil && entries["broadcast_id"] != .null
        if hasPlural && hasAlias { return .err("ambiguous_broadcast_ids") }
        if (hasPlural || hasAlias) && hasSingle { return .err("ambiguous_broadcast_ids") }
        if !hasPlural && !hasAlias && !hasSingle { return .err("broadcast_ids_required") }
        if hasSingle {
            guard let single = entries["broadcast_id"]?.strictString() else {
                return .err("invalid_broadcast_id")
            }
            return validateAndBuildAckRequest(singleBroadcastId: single)
        }
        let arrKey = hasPlural ? "broadcast_ids" : "ids"
        guard case .arrVal(let arr) = entries[arrKey] else {
            return .err("invalid_ack_batch")
        }
        if arr.isEmpty || arr.count > BroadcastsPolicy.maxAckBatch {
            return .err("invalid_ack_batch")
        }
        var ids: [String] = []
        ids.reserveCapacity(arr.count)
        for item in arr {
            guard let s = item.strictString() else { return .err("invalid_broadcast_id") }
            ids.append(s)
        }
        return validateAndBuildAckRequest(broadcastIds: ids)
    }

    public static func decodeAckResponseJson(
        _ rawJson: String
    ) -> BroadcastCodecResult<BroadcastAckResponse> {
        guard case .objVal(let entries) = BroadcastJson.parse(rawJson) else {
            return .err("malformed_json")
        }
        if let err = checkAllowedKeys(entries, allowed: ackResKeys) { return .err(err) }
        guard let count = entries["acknowledged_count"]?.strictInt(), count >= 0 else {
            return .err("invalid_acknowledged_count")
        }
        guard case .arrVal(let arr) = entries["acknowledged_ids"] else {
            return .err("invalid_acknowledged_ids")
        }
        var ids: [String] = []
        ids.reserveCapacity(arr.count)
        for item in arr {
            guard let clean = BroadcastsPolicy.canonicalUuid(item.strictString()) else {
                return .err("invalid_broadcast_id")
            }
            ids.append(clean)
        }
        if count != ids.count { return .err("acknowledged_count_mismatch") }
        return .ok(BroadcastAckResponse(acknowledgedCount: count, acknowledgedIds: ids))
    }

    private static func resolveOptionalAliasString(
        _ entries: [String: BroadcastJson],
        primaryKey: String,
        aliasKey: String,
        conflictError: String,
        typeError: String
    ) -> BroadcastCodecResult<String?> {
        let hasPrimary = entries[primaryKey] != nil && entries[primaryKey] != .null
        let hasAlias = entries[aliasKey] != nil && entries[aliasKey] != .null
        if !hasPrimary && !hasAlias { return .ok(nil) }
        var pVal: String?
        if hasPrimary {
            guard let s = entries[primaryKey]?.strictString() else { return .err(typeError) }
            pVal = s
        }
        var aVal: String?
        if hasAlias {
            guard let s = entries[aliasKey]?.strictString() else { return .err(typeError) }
            aVal = s
        }
        if let pVal, let aVal, pVal != aVal { return .err(conflictError) }
        return .ok(pVal ?? aVal)
    }

    private static func decodeNullableString(
        _ entries: [String: BroadcastJson],
        key: String,
        errorCode: String
    ) -> BroadcastCodecResult<String?> {
        guard let v = entries[key] else { return .ok(nil) }
        if v == .null { return .ok(nil) }
        guard let s = v.strictString() else { return .err(errorCode) }
        return .ok(s)
    }

    private static func decodeNullableStrictInt(
        _ entries: [String: BroadcastJson],
        key: String,
        errorCode: String
    ) -> BroadcastCodecResult<Int?> {
        guard let v = entries[key] else { return .ok(nil) }
        if v == .null { return .ok(nil) }
        guard let n = v.strictInt() else { return .err(errorCode) }
        return .ok(n)
    }
}
