import Foundation
import VipiCore

enum GroupRole: String, Codable, Hashable, Sendable { case owner, admin, member }
struct GroupMember: Codable, Identifiable, Equatable, Sendable {
    var id: UUID { user_id }
    let user_id: UUID
    let display_name: String
    let username: String
    let role: GroupRole
    let joined_epoch: Int
    let device_id: UUID?
    var chat_features_version: Int? = nil
}
struct GroupJoinRequest: Codable, Identifiable, Equatable, Sendable {
    let id: UUID
    let user_id: UUID
    var created_at_ms: Int64? = nil
    let expires_at: String
    let state: String
    var display_name: String? = nil
    var username: String? = nil

    func resolvedLabels(contact: ChatProfile?) -> (primary: String, secondary: String) {
        let trimmedDisplay = [contact?.display_name, display_name]
            .compactMap { Self.cleanLabel($0) }
            .first
        let trimmedHandle = [contact?.username, username]
            .compactMap { Self.cleanLabel($0) }
            .map { $0.hasPrefix("@") ? String($0.dropFirst()) : $0 }
            .first { !$0.isEmpty }
        let formattedHandle = trimmedHandle.map { "@\($0)" }
        let primary = trimmedDisplay ?? formattedHandle ?? String(localized: "Join request")
        let secondary: String
        if trimmedDisplay != nil, let formattedHandle {
            secondary = formattedHandle
        } else {
            secondary = String(localized: "Requested to join via invite link")
        }
        return (primary, secondary)
    }

    private static func cleanLabel(_ raw: String?) -> String? {
        guard let raw else { return nil }
        let stripped = String(
            raw.unicodeScalars.filter { scalar in
                // Preserve ZWJ (U+200D) and ZWNJ (U+200C) for emoji sequences and Indic/Persian scripts,
                // while stripping bidi overrides/isolates and all other control/format scalars.
                if scalar.value == 0x200C || scalar.value == 0x200D { return true }
                switch scalar.properties.generalCategory {
                case .control, .format, .surrogate, .privateUse, .unassigned: return false
                default: return true
                }
            }
        ).trimmingCharacters(in: .whitespacesAndNewlines)
        return stripped.isEmpty ? nil : stripped
    }
}
struct GroupInvitation: Codable, Identifiable, Equatable, Sendable {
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
    var instant_join: Bool? = nil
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
    var protocol_version: Int? = nil
    var instant_join: Bool? = nil
    var titleKey: Data? = nil
    var previewEpoch: Int = 1

    private enum CodingKeys: String, CodingKey {
        case group_id, title, member_count, max_members, already_member, expires_at, inviter, encrypted_preview,
            group_encrypted_title, protocol_version, instant_join
    }
}

struct GroupSnapshot: Codable, Identifiable, Equatable, Sendable {
    let id: UUID
    var title: String
    let epoch: Int
    let state: String
    var members: [GroupMember]
    var invitations: [GroupPendingInvitation]
    var encrypted_title: Data? = nil
    var invite_link: GroupInviteLinkSummary? = nil
    var protocol_version: Int? = nil
    var broadcast_seq: Int? = nil
    var last_acked_seq: Int? = nil
    var joined_seq: Int? = nil
    var push_level: String? = nil
    var member_count: Int? = nil
    var max_members: Int? = nil
    var my_role: GroupRole? = nil
    var join_requests: [GroupJoinRequest]? = nil
    var etiquette_mode: String? = nil
    var burst_hold_seconds: Int? = nil

    init(
        id: UUID, title: String, epoch: Int, state: String, members: [GroupMember],
        invitations: [GroupPendingInvitation], encrypted_title: Data? = nil,
        invite_link: GroupInviteLinkSummary? = nil, protocol_version: Int? = nil,
        broadcast_seq: Int? = nil, last_acked_seq: Int? = nil, joined_seq: Int? = nil,
        push_level: String? = nil, member_count: Int? = nil, max_members: Int? = nil,
        my_role: GroupRole? = nil, join_requests: [GroupJoinRequest]? = nil,
        etiquette_mode: String? = nil, burst_hold_seconds: Int? = nil
    ) {
        self.id = id
        self.title = title
        self.epoch = epoch
        self.state = state
        self.members = members
        self.invitations = invitations
        self.encrypted_title = encrypted_title
        self.invite_link = invite_link
        self.protocol_version = protocol_version
        self.broadcast_seq = broadcast_seq
        self.last_acked_seq = last_acked_seq
        self.joined_seq = joined_seq
        self.push_level = push_level
        self.member_count = member_count
        self.max_members = max_members
        self.my_role = my_role
        self.join_requests = join_requests
        self.etiquette_mode = etiquette_mode
        self.burst_hold_seconds = burst_hold_seconds
    }

    private enum CodingKeys: String, CodingKey {
        case id, title, epoch, state, members, invitations, encrypted_title, invite_link,
            protocol_version, broadcast_seq, last_acked_seq, joined_seq, push_level,
            member_count, max_members, my_role, join_requests, etiquette_mode, burst_hold_seconds
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(UUID.self, forKey: .id)
        title = try c.decodeIfPresent(String.self, forKey: .title) ?? ""
        epoch = try c.decode(Int.self, forKey: .epoch)
        state = try c.decode(String.self, forKey: .state)
        members = try c.decodeIfPresent([GroupMember].self, forKey: .members) ?? []
        invitations = try c.decodeIfPresent([GroupPendingInvitation].self, forKey: .invitations) ?? []
        encrypted_title = try c.decodeIfPresent(Data.self, forKey: .encrypted_title)
        invite_link = try c.decodeIfPresent(GroupInviteLinkSummary.self, forKey: .invite_link)
        protocol_version = try c.decodeIfPresent(Int.self, forKey: .protocol_version)
        broadcast_seq = try c.decodeIfPresent(Int.self, forKey: .broadcast_seq)
        last_acked_seq = try c.decodeIfPresent(Int.self, forKey: .last_acked_seq)
        joined_seq = try c.decodeIfPresent(Int.self, forKey: .joined_seq)
        push_level = try c.decodeIfPresent(String.self, forKey: .push_level)
        member_count = try c.decodeIfPresent(Int.self, forKey: .member_count)
        max_members = try c.decodeIfPresent(Int.self, forKey: .max_members)
        my_role = try c.decodeIfPresent(GroupRole.self, forKey: .my_role)
        join_requests = try c.decodeIfPresent([GroupJoinRequest].self, forKey: .join_requests)
        etiquette_mode = try c.decodeIfPresent(String.self, forKey: .etiquette_mode)
        burst_hold_seconds = try c.decodeIfPresent(Int.self, forKey: .burst_hold_seconds)
    }

    var effectiveProtocolVersion: Int { protocol_version ?? GroupProtocolNegotiation.protocolV1 }
    var isV2: Bool { effectiveProtocolVersion >= GroupProtocolNegotiation.protocolV2 }
    var isCompactSummary: Bool { members.isEmpty && (member_count ?? 0) > 0 }
    var effectiveMemberCount: Int { max(members.count, member_count ?? 0) }
    var effectiveMaxMembers: Int {
        let fallback = isV2 ? GroupsV2Policy.maxGroupMembersDefault : GroupsUpgrade.maximumPeople
        return min(max_members ?? fallback, GroupsV2Policy.maxGroupMembersHardCap)
    }
    var largeRoomBehavior: GroupLargeRoomBehavior {
        GroupsV2Policy.behavior(for: effectiveMemberCount)
    }
    var resolvedPushLevel: GroupPushLevel {
        push_level.flatMap(GroupPushLevel.init(rawValue:)) ?? largeRoomBehavior.defaultPushLevel
    }
    var resolvedEtiquettePreference: GroupEtiquettePreference {
        GroupEtiquettePreference.fromWire(modeRaw: etiquette_mode, burstHoldSeconds: burst_hold_seconds)
    }

    func role(for user: UUID) -> GroupRole? {
        members.first { $0.user_id == user }?.role ?? (isCompactSummary ? my_role : nil)
    }
    func canManage(_ user: UUID) -> Bool { role(for: user) == .owner || role(for: user) == .admin }
    func canRemove(_ actor: UUID, _ subject: UUID) -> Bool {
        guard !isCompactSummary, actor != subject, let target = role(for: subject) else { return false }
        return role(for: actor) == .owner || (role(for: actor) == .admin && target == .member)
    }
    func validate() throws {
        let validPlainTitle =
            !title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && title.unicodeScalars.count <= 80
        let cap = effectiveMaxMembers
        guard epoch >= 1, encrypted_title != nil || validPlainTitle, cap >= 2,
            cap <= GroupsV2Policy.maxGroupMembersHardCap
        else { throw GroupsFailure.invalidResponse }
        if isCompactSummary {
            guard effectiveMemberCount >= 1, effectiveMemberCount <= cap else {
                throw GroupsFailure.invalidResponse
            }
            return
        }
        guard members.count <= cap,
            Set(members.map(\.user_id)).count == members.count,
            members.filter({ $0.role == .owner }).count == 1
        else { throw GroupsFailure.invalidResponse }
    }
}
struct GroupPendingInvitation: Codable, Identifiable, Equatable, Sendable {
    let id: UUID
    let user_id: UUID
    let invited_by: UUID
    let expires_at: String
    let state: String
}
enum GroupDelivery: String, Codable, Sendable {
    case queued, sending, accepted, failed, expired, membershipChanged, identityChanged, received, withheld
}
struct GroupMessage: Codable, Identifiable, Equatable, Sendable {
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
    var etiquette: EtiquettePayload? = nil
    var heldUntilMs: Int64? = nil
    var attachments: [AttachmentManifest]? = nil
    var broadcastSeq: Int? = nil
    var paymentRequest: PaymentRequestPayload? = nil
    var callMe: CallMePayload? = nil
    var ignoredReactionEvent: Bool? = nil
    var renderID: String { "group:\(groupID.uuidString.lowercased()):\(id.uuidString.lowercased())" }

    var isNonTimelineEvent: Bool {
        ignoredReactionEvent == true || features?.reaction != nil || collabObj?.op == .patch
    }

    var isInFlightPendingSend: Bool {
        broadcastSeq == nil && (delivery == .queued || delivery == .sending)
    }

    var isUnsequencedTerminalFailure: Bool {
        broadcastSeq == nil
            && (delivery == .failed || delivery == .expired
                || delivery == .membershipChanged || delivery == .identityChanged)
    }

    /// Canonical inbox "latest message" comparison matching Android `compareEligibleForInbox`:
    /// sequenced GV2 messages outrank unsequenced legacy rows, then higher `broadcastSeq`,
    /// then later `createdAt`, then lexicographically larger lowercase `id`.
    static func isOrderedAfterForInbox(_ lhs: GroupMessage, _ rhs: GroupMessage) -> Bool {
        let lhsHasSeq = lhs.broadcastSeq != nil
        let rhsHasSeq = rhs.broadcastSeq != nil
        if lhsHasSeq != rhsHasSeq { return lhsHasSeq }
        if let lSeq = lhs.broadcastSeq, let rSeq = rhs.broadcastSeq, lSeq != rSeq {
            return lSeq > rSeq
        }
        if lhs.createdAt != rhs.createdAt { return lhs.createdAt > rhs.createdAt }
        return lhs.id.uuidString.lowercased() > rhs.id.uuidString.lowercased()
    }

    private var sortBucket: Int {
        if isInFlightPendingSend { return 3 }
        if isUnsequencedTerminalFailure { return 2 }
        if broadcastSeq != nil { return 1 }
        return 0
    }

    /// Strict total order: legacy v1 (0) < sequenced GV2 by `broadcastSeq` (1) < unsequenced
    /// terminal failures (2) < in-flight optimistic pending sends (3), tie-broken by `(createdAt, id)`.
    /// Use `GroupMessage.sorted(_:)` when sorting a group collection so pure v1 groups preserve pure
    /// `(createdAt, id)` order and `.failed`/`.expired` GV2 sends anchor at their exact timeline position.
    static func isOrderedBefore(_ lhs: GroupMessage, _ rhs: GroupMessage) -> Bool {
        let lhsKey = (lhs.sortBucket, lhs.broadcastSeq ?? 0, lhs.createdAt, lhs.id.uuidString.lowercased())
        let rhsKey = (rhs.sortBucket, rhs.broadcastSeq ?? 0, rhs.createdAt, rhs.id.uuidString.lowercased())
        return lhsKey < rhsKey
    }

    /// Orders a group message list with a strict total order:
    /// - Pure v1 groups (no `broadcastSeq`): chronological `(createdAt, id)`.
    /// - GV2 / upgraded v1→v2 groups: legacy v1 messages before `seq 1`, sequenced GV2 messages by
    ///   `(broadcastSeq, createdAt, id)`, unsequenced `.failed`/`.expired` sends anchored immediately
    ///   after the highest `broadcastSeq` with `createdAt <= msg.createdAt`, and in-flight `.queued`/
    ///   `.sending` optimistic sends at the tail.
    static func sorted(_ messages: [GroupMessage]) -> [GroupMessage] {
        guard messages.count > 1 else { return messages }
        let sequenced = messages.compactMap { msg -> (createdAt: Int64, seq: Int)? in
            guard let seq = msg.broadcastSeq else { return nil }
            return (msg.createdAt, seq)
        }
        guard !sequenced.isEmpty else {
            return messages.sorted {
                ($0.createdAt, $0.id.uuidString.lowercased()) < ($1.createdAt, $1.id.uuidString.lowercased())
            }
        }
        let sortedByTime = sequenced.sorted { lhs, rhs in
            lhs.createdAt != rhs.createdAt ? lhs.createdAt < rhs.createdAt : lhs.seq < rhs.seq
        }
        var prefixMaxSeq: [Int] = []
        prefixMaxSeq.reserveCapacity(sortedByTime.count)
        var runningMax = Int.min
        for entry in sortedByTime {
            runningMax = max(runningMax, entry.seq)
            prefixMaxSeq.append(runningMax)
        }
        func anchorSeq(for createdAt: Int64) -> Int {
            var lo = 0
            var hi = sortedByTime.count
            while lo < hi {
                let mid = (lo + hi) / 2
                if sortedByTime[mid].createdAt <= createdAt {
                    lo = mid + 1
                } else {
                    hi = mid
                }
            }
            return lo > 0 ? prefixMaxSeq[lo - 1] : 0
        }
        let keyed: [(key: (Int, Int, Int, Int64, String), message: GroupMessage)] = messages.map { msg in
            let id = msg.id.uuidString.lowercased()
            if msg.isInFlightPendingSend {
                return ((2, 0, 0, msg.createdAt, id), msg)
            }
            if let seq = msg.broadcastSeq {
                return ((1, seq, 0, msg.createdAt, id), msg)
            }
            if msg.isUnsequencedTerminalFailure {
                return ((1, anchorSeq(for: msg.createdAt), 1, msg.createdAt, id), msg)
            }
            return ((0, 0, 0, msg.createdAt, id), msg)
        }
        return keyed.sorted { $0.key < $1.key }.map(\.message)
    }

    static func sortedNewestFirst(_ messages: [GroupMessage]) -> [GroupMessage] {
        Array(sorted(messages).reversed())
    }
}
struct GroupLocalPreferences: Codable, Equatable, Sendable {
    static let maxOutOfOrderReadIDs = 128
    static let maxExplicitUnreadIDs = 256

    var muted = false
    var pinned_at_ms: Int64? = nil
    var archived = false
    var manual_unread = false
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
        case muted, pinned_at_ms, archived, manual_unread, lastReadTimestamp, lastReadMessageID,
            outOfOrderReadIDs, explicitUnreadIDs, draft, readIDs, pendingLegacyReads
    }

    init(
        muted: Bool = false,
        pinned_at_ms: Int64? = nil,
        archived: Bool = false,
        manual_unread: Bool = false,
        lastReadTimestamp: Int64? = nil,
        lastReadMessageID: UUID? = nil,
        outOfOrderReadIDs: Set<UUID> = [],
        explicitUnreadIDs: Set<UUID> = [],
        draft: String = ""
    ) {
        self.muted = muted
        self.pinned_at_ms = pinned_at_ms
        self.archived = archived
        self.manual_unread = manual_unread
        self.lastReadTimestamp = lastReadTimestamp
        self.lastReadMessageID = lastReadMessageID
        self.outOfOrderReadIDs = Self.bounded(outOfOrderReadIDs)
        self.explicitUnreadIDs = Self.boundedExplicitUnread(explicitUnreadIDs)
        self.draft = draft
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        muted = try c.decodeIfPresent(Bool.self, forKey: .muted) ?? false
        pinned_at_ms = try c.decodeIfPresent(Int64.self, forKey: .pinned_at_ms)
        archived = try c.decodeIfPresent(Bool.self, forKey: .archived) ?? false
        manual_unread = try c.decodeIfPresent(Bool.self, forKey: .manual_unread) ?? false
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
        try c.encodeIfPresent(pinned_at_ms, forKey: .pinned_at_ms)
        try c.encode(archived, forKey: .archived)
        try c.encode(manual_unread, forKey: .manual_unread)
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

    var chatListPrefs: ChatListPrefs {
        ChatListPrefs(
            muted: muted,
            pinned_at_ms: pinned_at_ms,
            archived: archived,
            manual_unread: manual_unread
        )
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
    static func toggled(
        _ person: UUID, in selected: Set<UUID>, account: UUID, occupied: Set<UUID> = [],
        maxMembers: Int = GroupsUpgrade.maximumPeople
    ) throws -> Set<UUID> {
        guard person != account, !occupied.contains(person) else { throw GroupsFailure.noPermission }
        var next = selected
        if next.remove(person) != nil { return next }
        let cap = min(max(2, maxMembers), GroupsV2Policy.maxGroupMembersHardCap)
        guard selected.count + occupied.count + 1 < cap else { throw GroupsFailure.groupFull }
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
            let group_message_id, let group_kind, ["message", "control", "skdm"].contains(group_kind)
        else { throw GroupsFailure.invalidResponse }
        return GroupIncoming(
            id: id, sender_id: sender_id, sender_device_id: sender_device_id, recipient_device_id: recipient_device_id,
            created_at: created_at, cipher_type: cipher_type, ciphertext: ciphertext, group_id: group_id,
            group_epoch: group_epoch, group_message_id: group_message_id, group_kind: group_kind)
    }
}
