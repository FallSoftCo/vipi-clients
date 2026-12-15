import Foundation
import VipiCore

enum GroupsUpgrade {
    static let protocolVersion = 1
    static func isEnvelopeRequest(method: String, path: String) -> Bool {
        if method == "GET", path == "/v1/messages/pending" { return true }
        let parts = path.split(separator: "/")
        guard parts.count >= 3, parts[0] == "v1", parts[1] == "messages", UUID(uuidString: String(parts[2])) != nil
        else { return false }
        return (method == "GET" && parts.count == 3) || (method == "POST" && parts.count == 4 && parts[3] == "receipt")
    }
    static let maximumPeople = 16
    static let muteDeliveryQualified = false
}
enum GroupRole: String, Codable, Hashable { case owner, admin, member }
struct GroupMember: Codable, Identifiable, Equatable {
    var id: UUID { user_id }
    let user_id: UUID
    let display_name: String
    let username: String
    let role: GroupRole
    let joined_epoch: Int
    let device_id: UUID?
    var chat_features_version: Int? = nil
}
struct GroupInvitation: Codable, Identifiable, Equatable {
    let id: UUID
    let group_id: UUID
    var title: String
    let invited_by: UUID
    let epoch: Int
    let expires_at: String
    var encrypted_title: Data? = nil
    var group_encrypted_title: Data? = nil
    var created_at_ms: Int64? = nil
}
struct GroupInviteLinkSummary: Codable, Equatable, Sendable {
    let id: UUID
    let group_id: UUID
    let created_by: UUID
    let created_at: String
    let expires_at: String
    let use_count: Int
}

struct GroupInviteLinkPreview: Decodable, Equatable, Sendable {
    let group_id: UUID
    var title: String
    let member_count: Int
    let max_members: Int
    let already_member: Bool
    let expires_at: String
    let inviter: ChatProfile
    let encrypted_preview: Data?
    let group_encrypted_title: Data?
    var titleKey: Data? = nil
    var previewEpoch: Int = 1

    private enum CodingKeys: String, CodingKey {
        case group_id, title, member_count, max_members, already_member, expires_at, inviter, encrypted_preview,
            group_encrypted_title
    }
}

struct GroupSnapshot: Codable, Identifiable, Equatable {
    let id: UUID
    var title: String
    let epoch: Int
    let state: String
    let members: [GroupMember]
    let invitations: [GroupPendingInvitation]
    var encrypted_title: Data? = nil
    var invite_link: GroupInviteLinkSummary? = nil
    func role(for user: UUID) -> GroupRole? { members.first { $0.user_id == user }?.role }
    func canManage(_ user: UUID) -> Bool { role(for: user) == .owner || role(for: user) == .admin }
    func canRemove(_ actor: UUID, _ subject: UUID) -> Bool {
        guard actor != subject, let target = role(for: subject) else { return false }
        return role(for: actor) == .owner || (role(for: actor) == .admin && target == .member)
    }
    func validate() throws {
        let validPlainTitle =
            !title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && title.unicodeScalars.count <= 80
        guard epoch >= 1, encrypted_title != nil || validPlainTitle,
            members.count <= GroupsUpgrade.maximumPeople,
            Set(members.map(\.user_id)).count == members.count,
            members.filter({ $0.role == .owner }).count == 1
        else { throw GroupsFailure.invalidResponse }
    }
}
struct GroupPendingInvitation: Codable, Identifiable, Equatable {
    let id: UUID
    let user_id: UUID
    let invited_by: UUID
    let expires_at: String
    let state: String
}
enum GroupDelivery: String, Codable {
    case queued, sending, accepted, failed, expired, membershipChanged, identityChanged, received, withheld
}
struct GroupMessage: Codable, Identifiable, Equatable {
    let id: UUID
    let groupID: UUID
    let epoch: Int
    let membershipRevision: Int
    let sender: UUID
    let text: String
    let createdAt: Int64
    var delivery: GroupDelivery
    var withheldReason: String? = nil
    var features: ChatFeatures? = nil
    var collabObj: VipiCollabPayload? = nil
    var silent: Bool? = nil
    var renderID: String { "group:\(groupID.uuidString.lowercased()):\(id.uuidString.lowercased())" }
}
struct GroupLocalPreferences: Codable, Equatable {
    static let maxOutOfOrderReadIDs = 128
    static let maxExplicitUnreadIDs = 256

    var muted = false
    /// Monotonic read watermark: any received message with `(createdAt, id)` at or before this
    /// cursor is considered read unless explicitly tracked in `explicitUnreadIDs`.
    var lastReadTimestamp: Int64? = nil
    var lastReadMessageID: UUID? = nil
    /// Bounded set for out-of-order visible reads ahead of the watermark.
    var outOfOrderReadIDs: Set<UUID> = []
    /// Bounded set for newly arriving / released messages with timestamps at or before the watermark
    /// (clock skew, offline delivery, or quarantine release).
    var explicitUnreadIDs: Set<UUID> = []
    /// Legacy IDs loaded from pre-watermark vaults; preserved across non-read edits (`saveDraft`,
    /// `setMuted`) until `markRead` compacts them safely into the watermark.
    var legacyReadIDs: Set<UUID> = []
    var draft = ""

    private enum CodingKeys: String, CodingKey {
        case muted, lastReadTimestamp, lastReadMessageID, outOfOrderReadIDs, explicitUnreadIDs, draft, readIDs,
            pendingLegacyReads
    }

    init(
        muted: Bool = false,
        lastReadTimestamp: Int64? = nil,
        lastReadMessageID: UUID? = nil,
        outOfOrderReadIDs: Set<UUID> = [],
        explicitUnreadIDs: Set<UUID> = [],
        draft: String = ""
    ) {
        self.muted = muted
        self.lastReadTimestamp = lastReadTimestamp
        self.lastReadMessageID = lastReadMessageID
        self.outOfOrderReadIDs = Self.bounded(outOfOrderReadIDs)
        self.explicitUnreadIDs = Self.boundedExplicitUnread(explicitUnreadIDs)
        self.draft = draft
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        muted = try c.decodeIfPresent(Bool.self, forKey: .muted) ?? false
        lastReadTimestamp = try c.decodeIfPresent(Int64.self, forKey: .lastReadTimestamp)
        lastReadMessageID = try c.decodeIfPresent(UUID.self, forKey: .lastReadMessageID)
        let decodedOutOfOrder = try c.decodeIfPresent([UUID].self, forKey: .outOfOrderReadIDs) ?? []
        outOfOrderReadIDs = Self.bounded(Set(decodedOutOfOrder))
        let decodedExplicitUnread = try c.decodeIfPresent([UUID].self, forKey: .explicitUnreadIDs) ?? []
        explicitUnreadIDs = Self.boundedExplicitUnread(Set(decodedExplicitUnread))
        let legacy =
            (try c.decodeIfPresent([UUID].self, forKey: .readIDs) ?? [])
            + (try c.decodeIfPresent([UUID].self, forKey: .pendingLegacyReads) ?? [])
        if !legacy.isEmpty {
            legacyReadIDs = Set(legacy)
            if outOfOrderReadIDs.isEmpty {
                outOfOrderReadIDs = Self.bounded(legacyReadIDs)
            }
        }
        draft = try c.decodeIfPresent(String.self, forKey: .draft) ?? ""
    }

    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(muted, forKey: .muted)
        try c.encodeIfPresent(lastReadTimestamp, forKey: .lastReadTimestamp)
        try c.encodeIfPresent(lastReadMessageID, forKey: .lastReadMessageID)
        let boundedOut = Self.bounded(outOfOrderReadIDs)
        if !boundedOut.isEmpty {
            try c.encode(boundedOut.sorted { $0.uuidString < $1.uuidString }, forKey: .outOfOrderReadIDs)
        }
        let boundedUnread = Self.boundedExplicitUnread(explicitUnreadIDs)
        if !boundedUnread.isEmpty {
            try c.encode(boundedUnread.sorted { $0.uuidString < $1.uuidString }, forKey: .explicitUnreadIDs)
        }
        if !legacyReadIDs.isEmpty {
            try c.encode(legacyReadIDs.sorted { $0.uuidString < $1.uuidString }, forKey: .pendingLegacyReads)
        }
        try c.encode(draft, forKey: .draft)
    }

    func isRead(id: UUID, createdAt: Int64) -> Bool {
        if explicitUnreadIDs.contains(id) { return false }
        if let ts = lastReadTimestamp {
            if createdAt < ts { return true }
            if createdAt == ts {
                guard let lastID = lastReadMessageID else { return true }
                if id.uuidString.lowercased() <= lastID.uuidString.lowercased() { return true }
            }
        }
        return outOfOrderReadIDs.contains(id) || legacyReadIDs.contains(id)
    }

    func isAtOrBeforeWatermark(id: UUID, createdAt: Int64) -> Bool {
        guard let ts = lastReadTimestamp else { return false }
        if createdAt < ts { return true }
        if createdAt == ts {
            guard let lastID = lastReadMessageID else { return true }
            return id.uuidString.lowercased() <= lastID.uuidString.lowercased()
        }
        return false
    }

    mutating func advanceWatermark(timestamp: Int64, messageID: UUID) {
        if let existingTs = lastReadTimestamp {
            if timestamp < existingTs { return }
            if timestamp == existingTs, let existingID = lastReadMessageID,
                messageID.uuidString.lowercased() <= existingID.uuidString.lowercased()
            {
                return
            }
        }
        lastReadTimestamp = timestamp
        lastReadMessageID = messageID
    }

    mutating func markRead(
        messages: [(id: UUID, createdAt: Int64)], unmatchedIDs: [UUID] = [],
        oldestUnread: (createdAt: Int64, id: UUID)? = nil
    ) {
        for entry in messages {
            explicitUnreadIDs.remove(entry.id)
            let canAdvance: Bool
            if let oldest = oldestUnread {
                canAdvance =
                    entry.createdAt < oldest.createdAt
                    || (entry.createdAt == oldest.createdAt
                        && entry.id.uuidString.lowercased() < oldest.id.uuidString.lowercased())
            } else {
                canAdvance = true
            }
            if canAdvance {
                advanceWatermark(timestamp: entry.createdAt, messageID: entry.id)
            } else {
                outOfOrderReadIDs.insert(entry.id)
            }
        }
        for entry in messages where isAtOrBeforeWatermark(id: entry.id, createdAt: entry.createdAt) {
            outOfOrderReadIDs.remove(entry.id)
        }
        for id in unmatchedIDs {
            explicitUnreadIDs.remove(id)
            outOfOrderReadIDs.insert(id)
        }
        outOfOrderReadIDs = Self.bounded(outOfOrderReadIDs)
        explicitUnreadIDs = Self.boundedExplicitUnread(explicitUnreadIDs)
        legacyReadIDs.removeAll()
    }

    private static func bounded(_ set: Set<UUID>) -> Set<UUID> {
        guard set.count > maxOutOfOrderReadIDs else { return set }
        return Set(set.sorted { $0.uuidString < $1.uuidString }.suffix(maxOutOfOrderReadIDs))
    }

    private static func boundedExplicitUnread(_ set: Set<UUID>) -> Set<UUID> {
        guard set.count > maxExplicitUnreadIDs else { return set }
        return Set(set.sorted { $0.uuidString < $1.uuidString }.suffix(maxExplicitUnreadIDs))
    }
}
enum GroupsFailure: Error {
    case reactionsUnavailable, invalidResponse, groupFull, noPermission, invalidName, invalidMessage, membershipChanged,
        identityChanged, notMember, retryRequiresReview, unapprovedMembership, holdCapacity
}

/// UI policy shared by creation and invite pickers. Pending invitations reserve
/// seats on the server; these checks only provide immediate local feedback.
enum GroupSelection {
    static func toggled(_ person: UUID, in selected: Set<UUID>, account: UUID, occupied: Set<UUID> = []) throws -> Set<
        UUID
    > {
        guard person != account, !occupied.contains(person) else { throw GroupsFailure.noPermission }
        var next = selected
        if next.remove(person) != nil { return next }
        guard selected.count + occupied.count + 1 < GroupsUpgrade.maximumPeople else { throw GroupsFailure.groupFull }
        next.insert(person)
        return next
    }
    static func name(_ text: String) throws -> String {
        let value = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !value.isEmpty, value.unicodeScalars.count <= 80,
            !value.unicodeScalars.contains(where: { CharacterSet.controlCharacters.contains($0) })
        else { throw GroupsFailure.invalidName }
        return value
    }
}

extension RoutedMessage.Received {
    func groupIncoming() throws -> GroupIncoming {
        guard let sender_id, let sender_device_id, let group_id, let group_epoch, group_epoch > 0,
            let group_message_id, let group_kind, ["message", "control"].contains(group_kind)
        else { throw GroupsFailure.invalidResponse }
        return GroupIncoming(
            id: id, sender_id: sender_id, sender_device_id: sender_device_id, recipient_device_id: recipient_device_id,
            created_at: created_at, cipher_type: cipher_type, ciphertext: ciphertext, group_id: group_id,
            group_epoch: group_epoch, group_message_id: group_message_id, group_kind: group_kind)
    }
}
