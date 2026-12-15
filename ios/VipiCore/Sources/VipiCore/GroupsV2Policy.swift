import Foundation

/// Synced per-member notification push tier for Groups v2.
public enum GroupPushLevel: String, Sendable, Equatable, Hashable, CaseIterable {
    case all = "all"
    case mentions = "mentions"
    case muted = "muted"
}

/// Deterministic UX & transport behavior derived solely from active group member count.
public struct GroupLargeRoomBehavior: Sendable, Equatable, Hashable {
    public let memberCount: Int
    public let isLargeGroup: Bool
    public let perMemberReadReceiptsEnabled: Bool
    public let perMemberDeliveryReceiptsEnabled: Bool
    public let typingIndicatorsEnabled: Bool
    public let defaultPushLevel: GroupPushLevel
    public let requireThumbnailFirstMedia: Bool
    public let maxMentionsPerMessage: Int
    public let maxTabSplitParticipants: Int
    public let maxPollOrRsvpActors: Int
    public let continuousTtsAutoplayAllowed: Bool
    public let ringAllOnVoiceCall: Bool
    public let broadcastPaymentProfile: Bool

    public init(
        memberCount: Int,
        isLargeGroup: Bool,
        perMemberReadReceiptsEnabled: Bool,
        perMemberDeliveryReceiptsEnabled: Bool,
        typingIndicatorsEnabled: Bool,
        defaultPushLevel: GroupPushLevel,
        requireThumbnailFirstMedia: Bool,
        maxMentionsPerMessage: Int,
        maxTabSplitParticipants: Int,
        maxPollOrRsvpActors: Int,
        continuousTtsAutoplayAllowed: Bool,
        ringAllOnVoiceCall: Bool,
        broadcastPaymentProfile: Bool
    ) {
        self.memberCount = memberCount
        self.isLargeGroup = isLargeGroup
        self.perMemberReadReceiptsEnabled = perMemberReadReceiptsEnabled
        self.perMemberDeliveryReceiptsEnabled = perMemberDeliveryReceiptsEnabled
        self.typingIndicatorsEnabled = typingIndicatorsEnabled
        self.defaultPushLevel = defaultPushLevel
        self.requireThumbnailFirstMedia = requireThumbnailFirstMedia
        self.maxMentionsPerMessage = maxMentionsPerMessage
        self.maxTabSplitParticipants = maxTabSplitParticipants
        self.maxPollOrRsvpActors = maxPollOrRsvpActors
        self.continuousTtsAutoplayAllowed = continuousTtsAutoplayAllowed
        self.ringAllOnVoiceCall = ringAllOnVoiceCall
        self.broadcastPaymentProfile = broadcastPaymentProfile
    }
}

/// Canonical Groups v2 scale limits and large-room UX guardrails shared identically across iOS
/// (`VipiCore`) and Android (`:core`).
public enum GroupsV2Policy: Sendable {
    public static let maxGroupMembersDefault = 250
    public static let maxGroupMembersHardCap = 500
    public static let largeGroupUxThreshold = 25
    public static let maxMentionsPerMessage = 10
    public static let maxTabSplitParticipants = 32
    public static let maxPollOrRsvpActors = 500
    public static let maxAttachmentsPerMessage = 4
    public static let continuousTtsAutoplayMaxMembers = 16
    public static let voiceCallRingAllMaxMembers = 16
    public static let paymentProfileBroadcastMaxMembers = 16
    public static let serverCiphertextTtlDays = 7
    public static let maxLiveMessagesPerGroup = 10_000

    public static func behavior(for memberCount: Int) -> GroupLargeRoomBehavior {
        let count = max(0, memberCount)
        let isLarge = count > largeGroupUxThreshold
        return GroupLargeRoomBehavior(
            memberCount: count,
            isLargeGroup: isLarge,
            perMemberReadReceiptsEnabled: !isLarge,
            perMemberDeliveryReceiptsEnabled: !isLarge,
            typingIndicatorsEnabled: !isLarge,
            defaultPushLevel: isLarge ? .mentions : .all,
            requireThumbnailFirstMedia: isLarge,
            maxMentionsPerMessage: maxMentionsPerMessage,
            maxTabSplitParticipants: min(count, maxTabSplitParticipants),
            maxPollOrRsvpActors: maxPollOrRsvpActors,
            continuousTtsAutoplayAllowed: count <= continuousTtsAutoplayMaxMembers,
            ringAllOnVoiceCall: count <= voiceCallRingAllMaxMembers,
            broadcastPaymentProfile: count <= paymentProfileBroadcastMaxMembers
        )
    }

    public static func isValidMemberLimit(_ limit: Int) -> Bool {
        (2...maxGroupMembersHardCap).contains(limit)
    }

    public static func isValidMentionCount(_ count: Int) -> Bool {
        (0...maxMentionsPerMessage).contains(count)
    }

    public static func isValidTabSplitParticipants(_ count: Int) -> Bool {
        (1...maxTabSplitParticipants).contains(count)
    }

    public static func isValidPollOrRsvpActors(_ count: Int) -> Bool {
        (1...maxPollOrRsvpActors).contains(count)
    }
}

/// Ordered reasons triggering mandatory Signal Sender Key rotation.
public enum SenderKeyRotationReason: String, Sendable, Equatable, Hashable, CaseIterable {
    case deviceReplaced = "device_replaced"
    case memberRemoved = "member_removed"
    case keyGenerationAdvanced = "key_generation_advanced"
    case messageLimitReached = "message_limit_reached"
    case keyAgeExpired = "key_age_expired"
}

public struct SenderKeyRotationState: Sendable, Equatable, Hashable {
    public let keyGeneration: Int
    public let serverKeyGeneration: Int
    public let createdAtMs: Int64
    public let messagesSent: Int
    public let memberRemovedSinceLastSend: Bool
    public let deviceReplaced: Bool

    public init(
        keyGeneration: Int,
        serverKeyGeneration: Int,
        createdAtMs: Int64,
        messagesSent: Int,
        memberRemovedSinceLastSend: Bool,
        deviceReplaced: Bool
    ) {
        self.keyGeneration = keyGeneration
        self.serverKeyGeneration = serverKeyGeneration
        self.createdAtMs = createdAtMs
        self.messagesSent = messagesSent
        self.memberRemovedSinceLastSend = memberRemovedSinceLastSend
        self.deviceReplaced = deviceReplaced
    }
}

public struct SenderKeyRotationDecision: Sendable, Equatable, Hashable {
    public let mustRotate: Bool
    public let reasons: [SenderKeyRotationReason]

    public init(mustRotate: Bool, reasons: [SenderKeyRotationReason]) {
        self.mustRotate = mustRotate
        self.reasons = reasons
    }
}

/// Mandatory Sender Key rotation policy:
/// - Every `REMOVE` / membership departure or `key_generation` bump
/// - Local device replacement
/// - `>= 2,000` messages sent under one Sender Key chain
/// - `>= 7 days` (`604_800_000 ms`) elapsed since key creation
public enum SenderKeyRotationPolicy: Sendable {
    public static let maxKeyAgeMs: Int64 = 7 * 24 * 60 * 60 * 1_000
    public static let maxMessagesPerKey = 2_000

    public static func evaluate(state: SenderKeyRotationState, nowMs: Int64) -> SenderKeyRotationDecision {
        var reasons: [SenderKeyRotationReason] = []
        reasons.reserveCapacity(5)
        if state.deviceReplaced {
            reasons.append(.deviceReplaced)
        }
        if state.memberRemovedSinceLastSend {
            reasons.append(.memberRemoved)
        }
        if state.serverKeyGeneration > state.keyGeneration {
            reasons.append(.keyGenerationAdvanced)
        }
        if state.messagesSent >= maxMessagesPerKey {
            reasons.append(.messageLimitReached)
        }
        if nowMs >= state.createdAtMs && (nowMs - state.createdAtMs) >= maxKeyAgeMs {
            reasons.append(.keyAgeExpired)
        }
        return SenderKeyRotationDecision(mustRotate: !reasons.isEmpty, reasons: reasons)
    }
}

public struct GroupProtocolUpgradeDecision: Sendable, Equatable, Hashable {
    public let eligibleForUpgrade: Bool
    public let targetVersion: Int
    public let blockingDeviceCount: Int

    public init(eligibleForUpgrade: Bool, targetVersion: Int, blockingDeviceCount: Int) {
        self.eligibleForUpgrade = eligibleForUpgrade
        self.targetVersion = targetVersion
        self.blockingDeviceCount = blockingDeviceCount
    }
}

/// Zero-downtime one-way protocol negotiation (`1 -> 2`).
public enum GroupProtocolNegotiation: Sendable {
    public static let protocolV1 = 1
    public static let protocolV2 = 2
    public static let headerName = "X-Vipi-Group-Protocol"

    public static func evaluateUpgrade(
        currentVersion: Int,
        activeMemberDeviceVersions: [Int]
    ) -> GroupProtocolUpgradeDecision {
        if currentVersion >= protocolV2 {
            return GroupProtocolUpgradeDecision(
                eligibleForUpgrade: false,
                targetVersion: currentVersion,
                blockingDeviceCount: 0
            )
        }
        guard currentVersion >= protocolV1, !activeMemberDeviceVersions.isEmpty else {
            return GroupProtocolUpgradeDecision(
                eligibleForUpgrade: false,
                targetVersion: currentVersion,
                blockingDeviceCount: 0
            )
        }
        let blocking = activeMemberDeviceVersions.filter { $0 < protocolV2 }.count
        if blocking == 0 {
            return GroupProtocolUpgradeDecision(
                eligibleForUpgrade: true,
                targetVersion: protocolV2,
                blockingDeviceCount: 0
            )
        }
        return GroupProtocolUpgradeDecision(
            eligibleForUpgrade: false,
            targetVersion: protocolV1,
            blockingDeviceCount: blocking
        )
    }

    public static func isValidTransition(from fromVersion: Int, to toVersion: Int) -> Bool {
        if fromVersion == protocolV1 && (toVersion == protocolV1 || toVersion == protocolV2) {
            return true
        }
        return fromVersion == protocolV2 && toVersion == protocolV2
    }
}

/// Upload/lifecycle state of an encrypted group media blob on the relay.
public enum GroupMediaBlobState: String, Sendable, Equatable, Hashable, CaseIterable {
    case uploading = "uploading"
    case ready = "ready"
    case cancelled = "cancelled"
    case expired = "expired"
}

/// Canonical `GroupMediaGrant` authorization record mirroring `vipi-backend/backend/vipi/media/service.py`.
public struct GroupMediaGrantRecord: Sendable, Equatable, Hashable {
    public let blobID: String
    public let groupID: String
    public let epochFloor: Int
    public let expiresAtMs: Int64

    public init(blobID: String, groupID: String, epochFloor: Int, expiresAtMs: Int64) {
        self.blobID = blobID
        self.groupID = groupID
        self.epochFloor = epochFloor
        self.expiresAtMs = expiresAtMs
    }
}

/// Input parameters for evaluating `GET /v1/media/{blob_id}/download` / `/ciphertext` authorization.
public struct GroupMediaDownloadRequest: Sendable, Equatable, Hashable {
    public let blobExists: Bool
    public let blobState: GroupMediaBlobState
    public let blobExpiresAtMs: Int64
    public let ownerID: String
    public let ownerDeviceID: String
    public let ownerDeletedOrSuspended: Bool
    public let requesterID: String
    public let requesterDeviceID: String
    public let blockedBetweenOwnerAndRequester: Bool
    public let groupGrant: GroupMediaGrantRecord?
    public let groupActive: Bool
    public let requesterIsActiveMember: Bool
    public let requesterJoinedEpoch: Int?
    public let nowMs: Int64

    public init(
        blobExists: Bool,
        blobState: GroupMediaBlobState,
        blobExpiresAtMs: Int64,
        ownerID: String,
        ownerDeviceID: String,
        ownerDeletedOrSuspended: Bool,
        requesterID: String,
        requesterDeviceID: String,
        blockedBetweenOwnerAndRequester: Bool,
        groupGrant: GroupMediaGrantRecord?,
        groupActive: Bool,
        requesterIsActiveMember: Bool,
        requesterJoinedEpoch: Int?,
        nowMs: Int64
    ) {
        self.blobExists = blobExists
        self.blobState = blobState
        self.blobExpiresAtMs = blobExpiresAtMs
        self.ownerID = ownerID
        self.ownerDeviceID = ownerDeviceID
        self.ownerDeletedOrSuspended = ownerDeletedOrSuspended
        self.requesterID = requesterID
        self.requesterDeviceID = requesterDeviceID
        self.blockedBetweenOwnerAndRequester = blockedBetweenOwnerAndRequester
        self.groupGrant = groupGrant
        self.groupActive = groupActive
        self.requesterIsActiveMember = requesterIsActiveMember
        self.requesterJoinedEpoch = requesterJoinedEpoch
        self.nowMs = nowMs
    }
}

/// Deterministic authorization verdict matching the backend `GroupMediaGrant` HTTP contract.
public struct GroupMediaDownloadDecision: Sendable, Equatable, Hashable {
    public let allowed: Bool
    public let httpStatus: Int
    public let errorCode: String?

    public init(allowed: Bool, httpStatus: Int, errorCode: String?) {
        self.allowed = allowed
        self.httpStatus = httpStatus
        self.errorCode = errorCode
    }
}

/// Result of validating `attachment_ids` on `POST /v1/groups/{id}/broadcast`.
public struct GroupMediaAttachmentValidation: Sendable, Equatable, Hashable {
    public let valid: Bool
    public let httpStatus: Int
    public let errorCode: String?
    public let canonicalBlobIDs: [String]

    public init(valid: Bool, httpStatus: Int, errorCode: String?, canonicalBlobIDs: [String]) {
        self.valid = valid
        self.httpStatus = httpStatus
        self.errorCode = errorCode
        self.canonicalBlobIDs = canonicalBlobIDs
    }
}

/// Canonical `GroupMediaGrant` contract shared between backend (`media/service.py`,
/// `groups/broadcast.py`), iOS (`VipiCore`), and Android (`:core`).
public enum GroupMediaGrantPolicy: Sendable {
    public static let broadcastGrantTtlMs: Int64 = 7 * 24 * 60 * 60 * 1_000

    public static func validateBroadcastAttachments(
        attachmentIDs: [String],
        mediaEnabled: Bool,
        mediaDraining: Bool,
        blobStatesByID: [String: GroupMediaBlobState]
    ) -> GroupMediaAttachmentValidation {
        if attachmentIDs.isEmpty {
            return GroupMediaAttachmentValidation(
                valid: true,
                httpStatus: 200,
                errorCode: nil,
                canonicalBlobIDs: []
            )
        }
        guard mediaEnabled else {
            return GroupMediaAttachmentValidation(
                valid: false,
                httpStatus: 404,
                errorCode: "media_unavailable",
                canonicalBlobIDs: []
            )
        }
        guard !mediaDraining else {
            return GroupMediaAttachmentValidation(
                valid: false,
                httpStatus: 503,
                errorCode: "media_draining",
                canonicalBlobIDs: []
            )
        }
        guard attachmentIDs.count <= GroupsV2Policy.maxAttachmentsPerMessage else {
            return GroupMediaAttachmentValidation(
                valid: false,
                httpStatus: 400,
                errorCode: "invalid_media_references",
                canonicalBlobIDs: []
            )
        }
        var seen: Set<String> = []
        var canonical: [String] = []
        canonical.reserveCapacity(attachmentIDs.count)
        for raw in attachmentIDs {
            guard let norm = canonicalUUIDOrNil(raw), seen.insert(norm).inserted else {
                return GroupMediaAttachmentValidation(
                    valid: false,
                    httpStatus: 400,
                    errorCode: "invalid_media_references",
                    canonicalBlobIDs: []
                )
            }
            canonical.append(norm)
        }
        canonical.sort()
        for id in canonical {
            switch blobStatesByID[id] {
            case .none, .cancelled, .expired:
                return GroupMediaAttachmentValidation(
                    valid: false,
                    httpStatus: 404,
                    errorCode: "media_unavailable",
                    canonicalBlobIDs: []
                )
            case .uploading:
                return GroupMediaAttachmentValidation(
                    valid: false,
                    httpStatus: 409,
                    errorCode: "media_not_ready",
                    canonicalBlobIDs: []
                )
            case .ready:
                break
            }
        }
        return GroupMediaAttachmentValidation(
            valid: true,
            httpStatus: 200,
            errorCode: nil,
            canonicalBlobIDs: canonical
        )
    }

    public static func evaluateDownload(_ request: GroupMediaDownloadRequest) -> GroupMediaDownloadDecision {
        guard request.blobExists,
            request.blobState == .ready,
            request.blobExpiresAtMs > request.nowMs,
            !request.ownerDeletedOrSuspended
        else {
            return GroupMediaDownloadDecision(
                allowed: false,
                httpStatus: 404,
                errorCode: "media_unavailable"
            )
        }
        let ownerID = request.ownerID.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let requesterID = request.requesterID.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let ownerDev = request.ownerDeviceID.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let requesterDev = request.requesterDeviceID.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if ownerID == requesterID && ownerDev == requesterDev {
            return GroupMediaDownloadDecision(allowed: true, httpStatus: 200, errorCode: nil)
        }
        guard !request.blockedBetweenOwnerAndRequester else {
            return GroupMediaDownloadDecision(
                allowed: false,
                httpStatus: 404,
                errorCode: "media_unavailable"
            )
        }
        if let grant = request.groupGrant,
            request.groupActive,
            request.requesterIsActiveMember,
            grant.expiresAtMs > request.nowMs,
            let joinedEpoch = request.requesterJoinedEpoch,
            joinedEpoch <= grant.epochFloor
        {
            return GroupMediaDownloadDecision(allowed: true, httpStatus: 200, errorCode: nil)
        }
        return GroupMediaDownloadDecision(
            allowed: false,
            httpStatus: 404,
            errorCode: "media_unavailable"
        )
    }

    private static func canonicalUUIDOrNil(_ raw: String) -> String? {
        let bytes = Array(raw.utf8)
        guard bytes.count == 36 else { return nil }
        var out = [UInt8](repeating: 0, count: 36)
        for i in 0..<36 {
            let b = bytes[i]
            if i == 8 || i == 13 || i == 18 || i == 23 {
                guard b == 0x2D else { return nil }
                out[i] = 0x2D
            } else if (0x30...0x39).contains(b) || (0x61...0x66).contains(b) {
                out[i] = b
            } else if (0x41...0x46).contains(b) {
                out[i] = b + 32
            } else {
                return nil
            }
        }
        return String(decoding: out, as: UTF8.self)
    }
}
