import Foundation
import VipiCore

/// Wire models and typed HTTP helpers for all Groups v2 endpoints (`routes_v2.py`).
struct GroupKeyClaimSkipped: Decodable, Equatable, Sendable {
    let user_id: UUID
    let reason: String
}

struct GroupKeyClaimResponse: Decodable, Equatable, Sendable {
    let group_id: UUID
    let bundles: [ClaimedKeys]
    let skipped: [GroupKeyClaimSkipped]
}

struct GroupBroadcastRequest: Sendable {
    let messageID: UUID
    let expectedEpoch: Int
    let kind: String
    let cipherType: Int
    let ciphertext: Data
    let attachmentIDs: [UUID]
    let mentionUserIDs: [UUID]
    let silent: Bool
    let wakeBucketAtMs: Int64?
    let createdAtMs: Int64?
    let deliveryMode: WireDeliveryMode?
    let burstHoldSeconds: Int?
    let memberWakeBucketsMs: [UUID: Int64]
    let memberDeliveryModes: [UUID: WireDeliveryMode]
    let memberBurstHoldSeconds: [UUID: Int]

    init(
        messageID: UUID,
        expectedEpoch: Int,
        kind: String = "message",
        cipherType: Int = GroupsV2SenderKeys.senderKeyCipherType,
        ciphertext: Data,
        attachmentIDs: [UUID] = [],
        mentionUserIDs: [UUID] = [],
        silent: Bool = false,
        wakeBucketAtMs: Int64? = nil,
        createdAtMs: Int64? = nil,
        deliveryMode: WireDeliveryMode? = nil,
        burstHoldSeconds: Int? = nil,
        memberWakeBucketsMs: [UUID: Int64] = [:],
        memberDeliveryModes: [UUID: WireDeliveryMode] = [:],
        memberBurstHoldSeconds: [UUID: Int] = [:]
    ) {
        self.messageID = messageID
        self.expectedEpoch = expectedEpoch
        self.kind = kind
        self.cipherType = cipherType
        self.ciphertext = ciphertext
        self.attachmentIDs = attachmentIDs
        self.mentionUserIDs = mentionUserIDs
        self.silent = silent
        self.wakeBucketAtMs = wakeBucketAtMs
        self.createdAtMs = createdAtMs
        self.deliveryMode = deliveryMode
        self.burstHoldSeconds = burstHoldSeconds
        self.memberWakeBucketsMs = memberWakeBucketsMs
        self.memberDeliveryModes = memberDeliveryModes
        self.memberBurstHoldSeconds = memberBurstHoldSeconds
    }
}

struct GroupBroadcastReceipt: Decodable, Equatable, Sendable {
    let group_id: UUID
    let seq: Int
    let message_id: UUID
    let epoch: Int
    let kind: String
    let created_at: String
    let expires_at: String
    let admitted: Bool
}

struct GroupBroadcastItem: Codable, Equatable, Sendable {
    let seq: Int
    let message_id: UUID
    let sender_id: UUID
    let sender_device_id: UUID
    let epoch: Int
    let kind: String
    let cipher_type: Int
    let ciphertext: Data
    let attachment_ids: [UUID]
    let silent: Bool
    let created_at: String
    let expires_at: String

    private enum CodingKeys: String, CodingKey {
        case seq, message_id, sender_id, sender_device_id, epoch, kind, cipher_type, ciphertext,
            attachment_ids, silent, created_at, expires_at
    }

    init(
        seq: Int, message_id: UUID, sender_id: UUID, sender_device_id: UUID, epoch: Int,
        kind: String, cipher_type: Int, ciphertext: Data, attachment_ids: [UUID] = [],
        silent: Bool = false, created_at: String, expires_at: String
    ) {
        self.seq = seq
        self.message_id = message_id
        self.sender_id = sender_id
        self.sender_device_id = sender_device_id
        self.epoch = epoch
        self.kind = kind
        self.cipher_type = cipher_type
        self.ciphertext = ciphertext
        self.attachment_ids = attachment_ids
        self.silent = silent
        self.created_at = created_at
        self.expires_at = expires_at
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        seq = try c.decode(Int.self, forKey: .seq)
        message_id = try c.decode(UUID.self, forKey: .message_id)
        sender_id = try c.decode(UUID.self, forKey: .sender_id)
        sender_device_id = try c.decode(UUID.self, forKey: .sender_device_id)
        epoch = try c.decode(Int.self, forKey: .epoch)
        kind = try c.decode(String.self, forKey: .kind)
        cipher_type = try c.decode(Int.self, forKey: .cipher_type)
        ciphertext = try c.decode(Data.self, forKey: .ciphertext)
        attachment_ids = try c.decodeIfPresent([UUID].self, forKey: .attachment_ids) ?? []
        silent = try c.decodeIfPresent(Bool.self, forKey: .silent) ?? false
        created_at = try c.decode(String.self, forKey: .created_at)
        expires_at = try c.decode(String.self, forKey: .expires_at)
    }

    func parseCreatedAtMs() throws -> Int64 {
        let parser = ISO8601DateFormatter()
        parser.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        var date = parser.date(from: created_at)
        if date == nil {
            parser.formatOptions = [.withInternetDateTime]
            date = parser.date(from: created_at)
        }
        guard let date, date.timeIntervalSince1970 >= 0, date.timeIntervalSince1970 < 10_000_000_000 else {
            throw GroupsFailure.invalidMessage
        }
        return Int64((date.timeIntervalSince1970 * 1000).rounded())
    }
}

struct GroupBroadcastPage: Decodable, Equatable, Sendable {
    let group_id: UUID
    let latest_seq: Int
    let joined_seq: Int
    let last_acked_seq: Int
    let has_more: Bool
    let messages: [GroupBroadcastItem]
}

struct GroupBroadcastAckResponse: Decodable, Equatable, Sendable {
    let group_id: UUID
    let last_acked_seq: Int
    let latest_seq: Int
}

struct GroupPushLevelResponse: Decodable, Equatable, Sendable {
    let group_id: UUID
    let push_level: String
    let etiquette_mode: String?
    let burst_hold_seconds: Int?

    var resolvedEtiquettePreference: GroupEtiquettePreference {
        GroupEtiquettePreference.fromWire(modeRaw: etiquette_mode, burstHoldSeconds: burst_hold_seconds)
    }
}

struct GroupSKDMBatchResponse: Decodable, Equatable, Sendable {
    let group_id: UUID
    let epoch: Int
    let delivered: [UUID]
    let skipped_blocked: [UUID]
    let skipped_stale_device: [UUID]
}

struct GroupSKDMRequestResponse: Decodable, Equatable, Sendable {
    let group_id: UUID
    let requester_id: UUID
    let requester_device_id: UUID
    let notified: [UUID]
    let skipped: [UUID]
}

struct GroupSKDMRequestItem: Decodable, Equatable, Sendable {
    let group_id: UUID
    let requester_id: UUID
    let requester_device_id: UUID
    let requested_at: String

    private enum CodingKeys: String, CodingKey {
        case group_id, requester_id, requester_device_id, requested_at
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        func decodeCanonicalUUID(_ key: CodingKeys) throws -> UUID {
            let raw = try c.decode(String.self, forKey: key)
            guard let uuid = UUID(uuidString: raw), uuid.uuidString.lowercased() == raw else {
                throw DecodingError.dataCorruptedError(
                    forKey: key, in: c, debugDescription: "Expected canonical lowercase UUID")
            }
            return uuid
        }
        group_id = try decodeCanonicalUUID(.group_id)
        requester_id = try decodeCanonicalUUID(.requester_id)
        requester_device_id = try decodeCanonicalUUID(.requester_device_id)
        let rawRequestedAt = try c.decode(String.self, forKey: .requested_at)
        guard Self.parseRequestedAt(rawRequestedAt) != nil else {
            throw DecodingError.dataCorruptedError(
                forKey: .requested_at, in: c, debugDescription: "Invalid requested_at ISO-8601 timestamp")
        }
        requested_at = rawRequestedAt
    }

    var requestedAtDate: Date? {
        Self.parseRequestedAt(requested_at)
    }

    static func parseRequestedAt(_ raw: String) -> Date? {
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        if let parsed = formatter.date(from: raw) { return parsed }
        formatter.formatOptions = [.withInternetDateTime]
        return formatter.date(from: raw)
    }
}

struct GroupSKDMRequestsListResponse: Decodable, Equatable, Sendable {
    let requests: [GroupSKDMRequestItem]
}

struct GroupDeclineJoinResponse: Decodable, Equatable, Sendable {
    let declined: Bool
    let request_id: UUID
    let epoch: Int
}

struct GroupUnchangedDetail: Decodable, Equatable, Sendable {
    let id: UUID
    let unchanged: Bool
    let epoch: Int
    let protocol_version: Int
    let broadcast_seq: Int
    let last_acked_seq: Int
    let push_level: String
    let member_count: Int
    let etiquette_mode: String?
    let burst_hold_seconds: Int?
}

enum GroupDetailDeltaResult: Decodable, Equatable, Sendable {
    case unchanged(GroupUnchangedDetail)
    case full(GroupSnapshot)

    private enum ProbeKeys: String, CodingKey { case unchanged }

    init(from decoder: Decoder) throws {
        let probe = try decoder.container(keyedBy: ProbeKeys.self)
        if (try? probe.decodeIfPresent(Bool.self, forKey: .unchanged)) == true {
            self = .unchanged(try GroupUnchangedDetail(from: decoder))
        } else {
            self = .full(try GroupSnapshot(from: decoder))
        }
    }
}

struct GroupPendingJoinResponse: Decodable, Equatable, Sendable {
    let group_id: UUID
    let status: String
    let request_id: UUID
    let instant_join: Bool
}

enum GroupInviteLinkJoinResult: Decodable, Equatable, Sendable {
    case joined(GroupSnapshot)
    case pendingApproval(GroupPendingJoinResponse)

    private enum ProbeKeys: String, CodingKey { case status }

    init(from decoder: Decoder) throws {
        let probe = try decoder.container(keyedBy: ProbeKeys.self)
        if (try? probe.decodeIfPresent(String.self, forKey: .status)) == "pending_approval" {
            self = .pendingApproval(try GroupPendingJoinResponse(from: decoder))
        } else {
            self = .joined(try GroupSnapshot(from: decoder))
        }
    }
}

extension GroupsAPI {
    static let maxGroupKeyClaimBatch = 50
    static let maxSKDMBatchSize = 100
    static let maxSKDMRequestSenders = 50
    static let maxJoinRequestApproveBatch = 50

    static func iso8601String(ms: Int64) -> String {
        RoutedMessage.formatISO8601UTC(epochMs: ms)
    }

    func detailDelta(_ id: UUID, sinceEpoch: Int?) async throws -> GroupDetailDeltaResult {
        let query = sinceEpoch.map { ["since_epoch": String($0)] } ?? [:]
        return try await transport.request(
            "GET", "/v1/groups/" + id.uuidString.lowercased(), device: device, query: query)
    }

    func claimGroupKeys(
        groupID: UUID, claims: [(userID: UUID, requestID: UUID)]
    ) async throws -> GroupKeyClaimResponse {
        guard (1...Self.maxGroupKeyClaimBatch).contains(claims.count) else {
            throw GroupsFailure.invalidMessage
        }
        let entries = claims.map { entry in
            [
                "user_id": entry.userID.uuidString.lowercased(),
                "request_id": entry.requestID.uuidString.lowercased()
            ]
        }
        let body = try JSONSerialization.data(withJSONObject: ["claims": entries], options: [.sortedKeys])
        return try await transport.request(
            "POST", "/v1/groups/\(groupID.uuidString.lowercased())/keys/claim", body: body, device: device)
    }

    func sendBroadcast(groupID: UUID, _ request: GroupBroadcastRequest) async throws -> GroupBroadcastReceipt {
        var payload: [String: Any] = [
            "message_id": request.messageID.uuidString.lowercased(),
            "expected_epoch": request.expectedEpoch,
            "kind": request.kind,
            "cipher_type": request.cipherType,
            "ciphertext": request.ciphertext.base64EncodedString(),
            "silent": request.silent
        ]
        if !request.attachmentIDs.isEmpty {
            payload["attachment_ids"] = Array(request.attachmentIDs.prefix(8)).map { $0.uuidString.lowercased() }
        }
        if !request.mentionUserIDs.isEmpty {
            payload["mention_user_ids"] = Array(
                request.mentionUserIDs.prefix(GroupsV2Policy.maxMentionsPerMessage)
            ).map { $0.uuidString.lowercased() }
        }
        if let deliveryMode = request.deliveryMode {
            payload["delivery_mode"] = deliveryMode.rawValue
        }
        if let wakeBucketAtMs = request.wakeBucketAtMs {
            payload["wake_bucket_at"] = Self.iso8601String(ms: wakeBucketAtMs)
        }
        if let burstHoldSeconds = request.burstHoldSeconds {
            payload["burst_hold_seconds"] = burstHoldSeconds
        }
        if !request.memberWakeBucketsMs.isEmpty {
            var wakes: [String: String] = [:]
            for (uid, wakeMs) in request.memberWakeBucketsMs {
                wakes[uid.uuidString.lowercased()] = Self.iso8601String(ms: wakeMs)
            }
            payload["member_wake_buckets"] = wakes
        }
        if !request.memberDeliveryModes.isEmpty {
            var modes: [String: String] = [:]
            for (uid, mode) in request.memberDeliveryModes {
                modes[uid.uuidString.lowercased()] = mode.rawValue
            }
            payload["member_delivery_modes"] = modes
        }
        if !request.memberBurstHoldSeconds.isEmpty {
            var holds: [String: Int] = [:]
            for (uid, holdSec) in request.memberBurstHoldSeconds {
                holds[uid.uuidString.lowercased()] = holdSec
            }
            payload["member_burst_hold_seconds"] = holds
        }
        if let createdAtMs = request.createdAtMs {
            payload["created_at"] = Self.iso8601String(ms: createdAtMs)
        }
        let body = try JSONSerialization.data(withJSONObject: payload, options: [.sortedKeys])
        return try await transport.request(
            "POST", "/v1/groups/\(groupID.uuidString.lowercased())/broadcast", body: body, device: device)
    }

    func fetchBroadcasts(
        groupID: UUID, afterSeq: Int = 0, limit: Int = 100
    ) async throws -> GroupBroadcastPage {
        let clampedLimit = max(1, min(200, limit))
        return try await transport.request(
            "GET", "/v1/groups/\(groupID.uuidString.lowercased())/broadcast", device: device,
            query: ["after_seq": String(max(0, afterSeq)), "limit": String(clampedLimit)])
    }

    func ackBroadcast(groupID: UUID, seq: Int) async throws -> GroupBroadcastAckResponse {
        let body = try JSONSerialization.data(withJSONObject: ["seq": max(0, seq)], options: [.sortedKeys])
        return try await transport.request(
            "POST", "/v1/groups/\(groupID.uuidString.lowercased())/broadcast/ack", body: body, device: device)
    }

    func setPushLevel(groupID: UUID, level: GroupPushLevel) async throws -> GroupPushLevelResponse {
        try await setGroupEtiquette(groupID: groupID, level: level, etiquette: nil)
    }

    func setGroupEtiquette(
        groupID: UUID,
        level: GroupPushLevel? = nil,
        etiquette: GroupEtiquettePreference? = nil
    ) async throws -> GroupPushLevelResponse {
        guard level != nil || etiquette != nil else { throw GroupsFailure.invalidMessage }
        var payload: [String: Any] = [:]
        if let level {
            payload["push_level"] = level.rawValue
        }
        if let pref = etiquette?.normalized() {
            payload["etiquette_mode"] = pref.mode.rawValue
            if pref.mode == .holdBurst, let holdSec = pref.effectiveBurstHoldSeconds {
                payload["burst_hold_seconds"] = holdSec
            }
        }
        let body = try JSONSerialization.data(withJSONObject: payload, options: [.sortedKeys])
        return try await transport.request(
            "PUT", "/v1/groups/\(groupID.uuidString.lowercased())/push-level", body: body, device: device)
    }

    func sendSKDMBatch(
        groupID: UUID, epoch: Int, envelopes: [GroupV2SealedSKDMEnvelope], createdAtMs: Int64? = nil
    ) async throws -> GroupSKDMBatchResponse {
        guard (1...Self.maxSKDMBatchSize).contains(envelopes.count) else {
            throw GroupsFailure.invalidMessage
        }
        var payload: [String: Any] = [
            "epoch": epoch,
            "envelopes": envelopes.map { env in
                [
                    "id": env.id.uuidString.lowercased(),
                    "recipient_id": env.recipient_id.uuidString.lowercased(),
                    "recipient_device_id": env.recipient_device_id.uuidString.lowercased(),
                    "cipher_type": env.cipher_type,
                    "ciphertext": env.ciphertext.base64EncodedString()
                ] as [String: Any]
            }
        ]
        if let createdAtMs {
            payload["created_at"] = Self.iso8601String(ms: createdAtMs)
        }
        let body = try JSONSerialization.data(withJSONObject: payload, options: [.sortedKeys])
        return try await transport.request(
            "POST", "/v1/groups/\(groupID.uuidString.lowercased())/skdm", body: body, device: device)
    }

    func requestSKDM(groupID: UUID, senderUserIDs: [UUID]) async throws -> GroupSKDMRequestResponse {
        let unique = Array(Set(senderUserIDs)).sorted { $0.uuidString < $1.uuidString }
        guard (1...Self.maxSKDMRequestSenders).contains(unique.count) else {
            throw GroupsFailure.invalidMessage
        }
        let body = try JSONSerialization.data(
            withJSONObject: ["sender_user_ids": unique.map { $0.uuidString.lowercased() }], options: [.sortedKeys])
        return try await transport.request(
            "POST", "/v1/groups/\(groupID.uuidString.lowercased())/skdm-request", body: body, device: device)
    }

    func fetchSKDMRequests() async throws -> GroupSKDMRequestsListResponse {
        try await transport.request("GET", "/v1/groups/skdm-requests", device: device)
    }

    func upgradeToV2(groupID: UUID) async throws -> GroupSnapshot {
        try await transport.request(
            "POST", "/v1/groups/\(groupID.uuidString.lowercased())/upgrade-v2", device: device)
    }

    func approveJoinRequests(
        groupID: UUID, requestID: UUID, expectedEpoch: Int, joinRequestIDs: [UUID]
    ) async throws -> GroupSnapshot {
        guard (1...Self.maxJoinRequestApproveBatch).contains(joinRequestIDs.count) else {
            throw GroupsFailure.invalidMessage
        }
        let payload: [String: Any] = [
            "request_id": requestID.uuidString.lowercased(),
            "expected_epoch": expectedEpoch,
            "join_request_ids": joinRequestIDs.map { $0.uuidString.lowercased() }
        ]
        let body = try JSONSerialization.data(withJSONObject: payload, options: [.sortedKeys])
        return try await transport.request(
            "POST", "/v1/groups/\(groupID.uuidString.lowercased())/join-requests/approve",
            body: body, device: device)
    }

    func declineJoinRequest(
        groupID: UUID, joinRequestID: UUID, requestID: UUID, expectedEpoch: Int
    ) async throws -> GroupDeclineJoinResponse {
        let payload: [String: Any] = [
            "request_id": requestID.uuidString.lowercased(),
            "expected_epoch": expectedEpoch
        ]
        let body = try JSONSerialization.data(withJSONObject: payload, options: [.sortedKeys])
        return try await transport.request(
            "POST",
            "/v1/groups/\(groupID.uuidString.lowercased())/join-requests/\(joinRequestID.uuidString.lowercased())/decline",
            body: body, device: device)
    }

    func joinInviteLinkOutcome(claimToken: String, request: UUID) async throws -> GroupInviteLinkJoinResult {
        let body = try JSONSerialization.data(
            withJSONObject: ["claim_token": claimToken, "request_id": request.uuidString.lowercased()],
            options: [.sortedKeys])
        return try await transport.request(
            "POST", "/v1/groups/invite-links/join", body: body, device: device)
    }

    func leaveV2(_ group: GroupSnapshot, request: UUID) async throws {
        let body = try JSONSerialization.data(
            withJSONObject: [
                "request_id": request.uuidString.lowercased(),
                "expected_epoch": group.epoch
            ],
            options: [.sortedKeys])
        let value: Flag = try await transport.request(
            "POST", "/v1/groups/\(group.id.uuidString.lowercased())/leave", body: body, device: device)
        guard value.left == true else { throw GroupsFailure.invalidResponse }
    }
}
