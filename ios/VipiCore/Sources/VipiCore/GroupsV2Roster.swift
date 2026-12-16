import CryptoKit
import Foundation
#if canImport(CoreFoundation)
import CoreFoundation
#endif

/// Member role inside Groups v2 canonical rosters and compact controls.
public enum GroupsV2Role: String, Sendable, Equatable, Hashable, CaseIterable {
    case owner = "owner"
    case admin = "admin"
    case member = "member"

    public static func fromWire(_ value: String) -> GroupsV2Role? {
        GroupsV2Role(rawValue: value.trimmingCharacters(in: .whitespacesAndNewlines).lowercased())
    }
}

public struct GroupsV2Member: Sendable, Equatable, Hashable {
    public let userID: String
    public let role: GroupsV2Role

    public var canonicalUserID: String {
        userID.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
    }

    public init(userID: String, role: GroupsV2Role) {
        self.userID = userID
        self.role = role
    }
}

public struct GroupsV2RoleChange: Sendable, Equatable, Hashable {
    public let userID: String
    public let newRole: GroupsV2Role

    public var canonicalUserID: String {
        userID.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
    }

    public init(userID: String, newRole: GroupsV2Role) {
        self.userID = userID
        self.newRole = newRole
    }
}

public struct GroupsV2Roster: Sendable, Equatable, Hashable {
    public let groupID: String
    public let epoch: Int
    public let revision: Int
    public let members: [GroupsV2Member]
    public let maxMembers: Int

    public var canonicalGroupID: String {
        groupID.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
    }

    public init(
        groupID: String,
        epoch: Int,
        revision: Int,
        members: [GroupsV2Member],
        maxMembers: Int = GroupsV2Policy.maxGroupMembersDefault
    ) {
        self.groupID = groupID
        self.epoch = epoch
        self.revision = revision
        self.members = members
        self.maxMembers = maxMembers
    }

    public func role(for userID: String) -> GroupsV2Role? {
        let needle = userID.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        return members.first { $0.canonicalUserID == needle }?.role
    }
}

/// Canonical deterministic `rosterHash(groupID, revision, sortedMembers)` using SHA-256 over
/// canonical UTF-8 lines (`vipi-group-roster-v2\n{lowercase_group_id}\n{revision}\n{uid}:{role}\n...`,
/// sorted lexicographically by lowercase UUID).
///
/// Mutable server `epoch` is intentionally excluded so server-only epoch bumps (`invite`, `accept`,
/// `decline-join`, `upgrade-v2`) and v1→v2 upgrades never break the cryptographic hash chain.
public enum GroupsV2RosterHash: Sendable {
    private static let domainTag = "vipi-group-roster-v2"

    public static func computeDigestBytes(
        groupID: String,
        revision: Int,
        members: [GroupsV2Member]
    ) -> Data {
        let canonicalGID = groupID.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let sorted = members.map { ($0.canonicalUserID, $0.role.rawValue) }.sorted { $0.0 < $1.0 }
        var lines: [String] = []
        lines.reserveCapacity(3 + sorted.count)
        lines.append(domainTag)
        lines.append(canonicalGID)
        lines.append(String(revision))
        for (uid, role) in sorted {
            lines.append("\(uid):\(role)")
        }
        let preimage = lines.joined(separator: "\n") + "\n"
        return Data(SHA256.hash(data: Data(preimage.utf8)))
    }

    public static func computeDigestBytes(
        groupID: String,
        epoch _: Int,
        revision: Int,
        members: [GroupsV2Member]
    ) -> Data {
        computeDigestBytes(groupID: groupID, revision: revision, members: members)
    }

    public static func compute(
        groupID: String,
        revision: Int,
        members: [GroupsV2Member]
    ) -> String {
        computeDigestBytes(groupID: groupID, revision: revision, members: members)
            .base64EncodedString()
    }

    public static func compute(
        groupID: String,
        epoch _: Int,
        revision: Int,
        members: [GroupsV2Member]
    ) -> String {
        compute(groupID: groupID, revision: revision, members: members)
    }

    public static func compute(roster: GroupsV2Roster) -> String {
        compute(
            groupID: roster.groupID,
            revision: roster.revision,
            members: roster.members
        )
    }

    public static func computeHex(
        groupID: String,
        revision: Int,
        members: [GroupsV2Member]
    ) -> String {
        computeDigestBytes(groupID: groupID, revision: revision, members: members)
            .map { String(format: "%02x", $0) }
            .joined()
    }

    public static func computeHex(
        groupID: String,
        epoch _: Int,
        revision: Int,
        members: [GroupsV2Member]
    ) -> String {
        computeHex(groupID: groupID, revision: revision, members: members)
    }
}

public enum CompactGroupControlAction: String, Sendable, Equatable, Hashable, CaseIterable {
    case add = "add"
    case remove = "remove"
    case roleChanged = "role_changed"
    case titleRotated = "title_rotated"
    case resync = "resync"
}

public struct CompactGroupControlDelta: Sendable, Equatable, Hashable {
    public let added: [GroupsV2Member]
    public let removed: [String]
    public let roleChanges: [GroupsV2RoleChange]
    public let titleRotated: Bool
    public let resync: Bool

    public init(
        added: [GroupsV2Member] = [],
        removed: [String] = [],
        roleChanges: [GroupsV2RoleChange] = [],
        titleRotated: Bool = false,
        resync: Bool = false
    ) {
        self.added = added
        self.removed = removed
        self.roleChanges = roleChanges
        self.titleRotated = titleRotated
        self.resync = resync
    }
}

public struct CompactGroupControl: Sendable, Equatable, Hashable {
    public static let version = 2
    public static let titleKeyBytes = 32

    public let version: Int
    public let groupID: String
    public let action: CompactGroupControlAction
    public let epoch: Int
    public let fromRevision: Int
    public let toRevision: Int
    public let prevRosterHash: String
    public let nextRosterHash: String
    public let delta: CompactGroupControlDelta
    public let actorID: String
    public let titleKeyB64: String?
    public let rotateSenderKey: Bool

    public init(
        version: Int = CompactGroupControl.version,
        groupID: String,
        action: CompactGroupControlAction,
        epoch: Int,
        fromRevision: Int,
        toRevision: Int,
        prevRosterHash: String,
        nextRosterHash: String,
        delta: CompactGroupControlDelta,
        actorID: String,
        titleKeyB64: String? = nil,
        rotateSenderKey: Bool = false
    ) {
        self.version = version
        self.groupID = groupID
        self.action = action
        self.epoch = epoch
        self.fromRevision = fromRevision
        self.toRevision = toRevision
        self.prevRosterHash = prevRosterHash
        self.nextRosterHash = nextRosterHash
        self.delta = delta
        self.actorID = actorID
        self.titleKeyB64 = titleKeyB64
        self.rotateSenderKey = rotateSenderKey
    }

    public func toCanonicalJSON() -> String {
        let addedArr: [CollabJsonValue] = delta.added.map {
            .object(["role": .string($0.role.rawValue), "user_id": .string($0.canonicalUserID)])
        }
        let removedArr: [CollabJsonValue] = delta.removed.map {
            .string($0.trimmingCharacters(in: .whitespacesAndNewlines).lowercased())
        }
        let roleArr: [CollabJsonValue] = delta.roleChanges.map {
            .object(["role": .string($0.newRole.rawValue), "user_id": .string($0.canonicalUserID)])
        }
        let deltaObj: CollabJsonValue = .object([
            "added": .array(addedArr),
            "removed": .array(removedArr),
            "resync": .bool(delta.resync),
            "role_changed": .array(roleArr),
            "title_rotated": .bool(delta.titleRotated)
        ])
        let root: CollabJsonValue = .object([
            "action": .string(action.rawValue),
            "actor_id": .string(actorID.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()),
            "delta": deltaObj,
            "epoch": .int(Int64(epoch)),
            "from_revision": .int(Int64(fromRevision)),
            "group_id": .string(groupID.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()),
            "next_roster_hash": .string(nextRosterHash),
            "prev_roster_hash": .string(prevRosterHash),
            "rotate_sender_key": .bool(rotateSenderKey),
            "title_key_b64": titleKeyB64.map { .string($0) } ?? .null,
            "to_revision": .int(Int64(toRevision)),
            "version": .int(Int64(version))
        ])
        return root.canonicalJSONString
    }

    public static func fromJSON(_ dict: [String: Any]) throws -> CompactGroupControl {
        guard
            let version = strictInt(dict["version"]),
            let groupID = dict["group_id"] as? String,
            let actionWire = dict["action"] as? String,
            let epoch = strictInt(dict["epoch"]),
            let fromRev = strictInt(dict["from_revision"]),
            let toRev = strictInt(dict["to_revision"]),
            let prevHash = dict["prev_roster_hash"] as? String,
            let nextHash = dict["next_roster_hash"] as? String,
            let actorID = dict["actor_id"] as? String
        else {
            throw GroupsV2ValidationError.invalidJSON
        }
        guard let action = CompactGroupControlAction(rawValue: actionWire) else {
            throw GroupsV2ValidationError.invalidDelta
        }
        guard let deltaDict = dict["delta"] as? [String: Any] else {
            throw GroupsV2ValidationError.invalidDelta
        }
        let added: [GroupsV2Member] = try parseOptionalArray(deltaDict["added"]).map { rawEntry in
            guard let entry = rawEntry as? [String: Any],
                let uid = entry["user_id"] as? String,
                let roleWire = entry["role"] as? String,
                let role = GroupsV2Role.fromWire(roleWire)
            else {
                throw GroupsV2ValidationError.invalidDelta
            }
            return GroupsV2Member(userID: uid, role: role)
        }
        let removed: [String] = try parseOptionalArray(deltaDict["removed"]).map { rawUID in
            guard let uid = rawUID as? String else {
                throw GroupsV2ValidationError.invalidDelta
            }
            return uid
        }
        let roleChanges: [GroupsV2RoleChange] = try parseOptionalArray(deltaDict["role_changed"]).map { rawEntry in
            guard let entry = rawEntry as? [String: Any],
                let uid = entry["user_id"] as? String,
                let roleWire = entry["role"] as? String,
                let role = GroupsV2Role.fromWire(roleWire)
            else {
                throw GroupsV2ValidationError.invalidDelta
            }
            return GroupsV2RoleChange(userID: uid, newRole: role)
        }
        let titleKeyB64: String?
        if let rawTk = dict["title_key_b64"], !(rawTk is NSNull) {
            guard let tk = rawTk as? String else {
                throw GroupsV2ValidationError.invalidJSON
            }
            titleKeyB64 = tk
        } else {
            titleKeyB64 = nil
        }

        return CompactGroupControl(
            version: version,
            groupID: groupID,
            action: action,
            epoch: epoch,
            fromRevision: fromRev,
            toRevision: toRev,
            prevRosterHash: prevHash,
            nextRosterHash: nextHash,
            delta: CompactGroupControlDelta(
                added: added,
                removed: removed,
                roleChanges: roleChanges,
                titleRotated: try strictOptionalBool(deltaDict["title_rotated"]),
                resync: try strictOptionalBool(deltaDict["resync"])
            ),
            actorID: actorID,
            titleKeyB64: titleKeyB64,
            rotateSenderKey: try strictOptionalBool(dict["rotate_sender_key"])
        )
    }

    private static func strictInt(_ raw: Any?) -> Int? {
        guard let raw else { return nil }
        if let num = raw as? NSNumber {
            #if canImport(CoreFoundation)
            if CFGetTypeID(num) == CFBooleanGetTypeID() { return nil }
            #endif
            let doubleVal = num.doubleValue
            guard doubleVal.isFinite, doubleVal.rounded(.towardZero) == doubleVal else { return nil }
            let int64Val = num.int64Value
            guard int64Val >= Int64(Int32.min), int64Val <= Int64(Int32.max) else { return nil }
            return Int(int64Val)
        }
        return nil
    }

    private static func strictOptionalBool(_ raw: Any?) throws -> Bool {
        guard let raw, !(raw is NSNull) else { return false }
        guard let num = raw as? NSNumber else {
            throw GroupsV2ValidationError.invalidJSON
        }
        #if canImport(CoreFoundation)
        guard CFGetTypeID(num) == CFBooleanGetTypeID() else {
            throw GroupsV2ValidationError.invalidJSON
        }
        #endif
        return num.boolValue
    }

    private static func parseOptionalArray(_ raw: Any?) throws -> [Any] {
        guard let raw, !(raw is NSNull) else { return [] }
        guard let arr = raw as? [Any] else {
            throw GroupsV2ValidationError.invalidDelta
        }
        return arr
    }
}

public enum GroupsV2ValidationError: Error, Sendable, Equatable, Hashable {
    case unsupportedVersion
    case groupIDMismatch
    case actorSenderMismatch
    case actorNotMember
    case revisionMismatch
    case invalidRevisionStep
    case epochRegression
    case prevRosterHashMismatch
    case nextRosterHashMismatch
    case unauthorizedAction
    case missingMandatorySenderKeyRotation
    case invalidDelta
    case invalidTitleKey
    case groupCapacityExceeded
    case invalidRoster
    case rosterHashMismatch
    case invalidCompression
    case invalidJSON
    case invalidKind
    case invalidUUID
    case distributionIDMismatch
    case invalidKeyGeneration
    case invalidSKDM
    case invalidBootstrapRoster
    case invalidEpoch
    case invalidRevision
    case invalidTimestamp
    case emptyContent

    public var wireCode: String {
        switch self {
        case .unsupportedVersion: return "unsupported_version"
        case .groupIDMismatch: return "group_id_mismatch"
        case .actorSenderMismatch: return "actor_sender_mismatch"
        case .actorNotMember: return "actor_not_member"
        case .revisionMismatch: return "revision_mismatch"
        case .invalidRevisionStep: return "invalid_revision_step"
        case .epochRegression: return "epoch_regression"
        case .prevRosterHashMismatch: return "prev_roster_hash_mismatch"
        case .nextRosterHashMismatch: return "next_roster_hash_mismatch"
        case .unauthorizedAction: return "unauthorized_action"
        case .missingMandatorySenderKeyRotation: return "missing_mandatory_sender_key_rotation"
        case .invalidDelta: return "invalid_delta"
        case .invalidTitleKey: return "invalid_title_key"
        case .groupCapacityExceeded: return "group_capacity_exceeded"
        case .invalidRoster: return "invalid_roster"
        case .rosterHashMismatch: return "roster_hash_mismatch"
        case .invalidCompression: return "invalid_compression"
        case .invalidJSON: return "invalid_json"
        case .invalidKind: return "invalid_kind"
        case .invalidUUID: return "invalid_uuid"
        case .distributionIDMismatch: return "distribution_id_mismatch"
        case .invalidKeyGeneration: return "invalid_key_generation"
        case .invalidSKDM: return "invalid_skdm"
        case .invalidBootstrapRoster: return "invalid_bootstrap_roster"
        case .invalidEpoch: return "invalid_epoch"
        case .invalidRevision: return "invalid_revision"
        case .invalidTimestamp: return "invalid_timestamp"
        case .emptyContent: return "empty_content"
        }
    }
}

/// Strict hash-chained state transition validator for `CompactGroupControl`.
public enum GroupsV2ControlValidator: Sendable {
    public static func applyCompactControl(
        currentRoster: GroupsV2Roster,
        control: CompactGroupControl,
        authenticatedSender: String,
        envelopeEpoch: Int? = nil
    ) throws -> GroupsV2Roster {
        guard control.version == CompactGroupControl.version else {
            throw GroupsV2ValidationError.unsupportedVersion
        }
        let groupID = currentRoster.canonicalGroupID
        guard control.groupID.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() == groupID else {
            throw GroupsV2ValidationError.groupIDMismatch
        }
        let sender = authenticatedSender.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard sender == control.actorID.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() else {
            throw GroupsV2ValidationError.actorSenderMismatch
        }

        var memberMap: [String: GroupsV2Role] = [:]
        memberMap.reserveCapacity(currentRoster.members.count)
        for m in currentRoster.members {
            if memberMap.updateValue(m.role, forKey: m.canonicalUserID) != nil {
                throw GroupsV2ValidationError.invalidRoster
            }
        }
        guard let actorRole = memberMap[sender] else { throw GroupsV2ValidationError.actorNotMember }

        guard control.fromRevision == currentRoster.revision else {
            throw GroupsV2ValidationError.revisionMismatch
        }
        if control.action == .resync {
            guard control.toRevision == control.fromRevision else {
                throw GroupsV2ValidationError.invalidRevisionStep
            }
            guard control.epoch == currentRoster.epoch else { throw GroupsV2ValidationError.epochRegression }
        } else {
            guard control.toRevision == control.fromRevision + 1 else {
                throw GroupsV2ValidationError.invalidRevisionStep
            }
            guard control.epoch >= currentRoster.epoch else { throw GroupsV2ValidationError.epochRegression }
        }
        if let envelopeEpoch {
            guard control.epoch == envelopeEpoch else { throw GroupsV2ValidationError.invalidEpoch }
        }

        guard control.prevRosterHash == GroupsV2RosterHash.compute(roster: currentRoster) else {
            throw GroupsV2ValidationError.prevRosterHashMismatch
        }
        if let titleKey = control.titleKeyB64 {
            guard actorRole == .owner || actorRole == .admin,
                control.action == .add || control.action == .titleRotated || control.action == .resync
            else {
                throw GroupsV2ValidationError.invalidTitleKey
            }
            try groupsV2ValidateTitleKeyB64(titleKey)
        }

        let maxAllowed = min(currentRoster.maxMembers, GroupsV2Policy.maxGroupMembersHardCap)
        try applyDelta(
            memberMap: &memberMap,
            control: control,
            sender: sender,
            actorRole: actorRole,
            maxAllowed: maxAllowed
        )

        let sortedNextMembers = memberMap.keys.sorted().map { GroupsV2Member(userID: $0, role: memberMap[$0]!) }
        let computedNextHash = GroupsV2RosterHash.compute(
            groupID: groupID,
            revision: control.toRevision,
            members: sortedNextMembers
        )
        guard control.nextRosterHash == computedNextHash else {
            throw GroupsV2ValidationError.nextRosterHashMismatch
        }

        return GroupsV2Roster(
            groupID: groupID,
            epoch: control.epoch,
            revision: control.toRevision,
            members: sortedNextMembers,
            maxMembers: currentRoster.maxMembers
        )
    }

    private static func applyDelta(
        memberMap: inout [String: GroupsV2Role],
        control: CompactGroupControl,
        sender: String,
        actorRole: GroupsV2Role,
        maxAllowed: Int
    ) throws {
        let delta = control.delta
        switch control.action {
        case .add:
            guard actorRole == .owner || actorRole == .admin else {
                throw GroupsV2ValidationError.unauthorizedAction
            }
            guard
                !delta.added.isEmpty,
                delta.removed.isEmpty,
                delta.roleChanges.isEmpty,
                !delta.titleRotated,
                !delta.resync
            else {
                throw GroupsV2ValidationError.invalidDelta
            }
            for added in delta.added {
                let uid = added.canonicalUserID
                guard !uid.isEmpty && memberMap[uid] == nil else { throw GroupsV2ValidationError.invalidDelta }
                if added.role == .owner || (added.role == .admin && actorRole != .owner) {
                    throw GroupsV2ValidationError.unauthorizedAction
                }
                memberMap[uid] = added.role
            }
            guard memberMap.count <= maxAllowed else { throw GroupsV2ValidationError.groupCapacityExceeded }

        case .remove:
            guard
                !delta.removed.isEmpty,
                delta.added.isEmpty,
                delta.roleChanges.isEmpty,
                !delta.titleRotated,
                !delta.resync
            else {
                throw GroupsV2ValidationError.invalidDelta
            }
            guard control.rotateSenderKey else {
                throw GroupsV2ValidationError.missingMandatorySenderKeyRotation
            }
            var seen: Set<String> = []
            for rawUID in delta.removed {
                let uid = rawUID.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
                guard seen.insert(uid).inserted, let targetRole = memberMap[uid] else {
                    throw GroupsV2ValidationError.invalidDelta
                }
                if uid == sender {
                    if targetRole == .owner && memberMap.count > 1 {
                        throw GroupsV2ValidationError.unauthorizedAction
                    }
                } else {
                    let permitted =
                        (actorRole == .owner && targetRole != .owner)
                        || (actorRole == .admin && targetRole == .member)
                    guard permitted else { throw GroupsV2ValidationError.unauthorizedAction }
                }
                memberMap.removeValue(forKey: uid)
            }

        case .roleChanged:
            guard actorRole == .owner else { throw GroupsV2ValidationError.unauthorizedAction }
            guard
                !delta.roleChanges.isEmpty,
                delta.added.isEmpty,
                delta.removed.isEmpty,
                !delta.titleRotated,
                !delta.resync
            else {
                throw GroupsV2ValidationError.invalidDelta
            }
            var seen: Set<String> = []
            for change in delta.roleChanges {
                let uid = change.canonicalUserID
                guard seen.insert(uid).inserted, let currentRole = memberMap[uid], currentRole != change.newRole else {
                    throw GroupsV2ValidationError.invalidDelta
                }
                memberMap[uid] = change.newRole
            }
            guard memberMap.values.filter({ $0 == .owner }).count == 1 else {
                throw GroupsV2ValidationError.invalidRoster
            }

        case .titleRotated:
            guard actorRole == .owner || actorRole == .admin else {
                throw GroupsV2ValidationError.unauthorizedAction
            }
            guard
                delta.titleRotated,
                delta.added.isEmpty,
                delta.removed.isEmpty,
                delta.roleChanges.isEmpty,
                !delta.resync
            else {
                throw GroupsV2ValidationError.invalidDelta
            }
            guard control.titleKeyB64 != nil else { throw GroupsV2ValidationError.invalidTitleKey }

        case .resync:
            guard actorRole == .owner || actorRole == .admin else {
                throw GroupsV2ValidationError.unauthorizedAction
            }
            guard
                delta.resync,
                delta.added.isEmpty,
                delta.removed.isEmpty,
                delta.roleChanges.isEmpty,
                !delta.titleRotated
            else {
                throw GroupsV2ValidationError.invalidDelta
            }
        }
    }
}
