import Foundation
import zlib

/// Compact raw or zlib-compressed canonical full-roster + `title_key` bootstrap packet for newly
/// joining or reinstalled members, strictly verified against `GroupsV2RosterHash`.
public struct BootstrapRosterPacket: Sendable, Equatable, Hashable {
    public static let version = 2
    public static let maxDecompressedBytes = 262_144

    public let version: Int
    public let groupID: String
    public let epoch: Int
    public let revision: Int
    public let keyGeneration: Int
    public let maxMembers: Int
    public let rosterHash: String
    public let members: [GroupsV2Member]
    public let titleKeyB64: String?

    public init(
        version: Int = BootstrapRosterPacket.version,
        groupID: String,
        epoch: Int,
        revision: Int,
        keyGeneration: Int,
        maxMembers: Int = GroupsV2Policy.maxGroupMembersDefault,
        rosterHash: String,
        members: [GroupsV2Member],
        titleKeyB64: String? = nil
    ) {
        self.version = version
        self.groupID = groupID
        self.epoch = epoch
        self.revision = revision
        self.keyGeneration = keyGeneration
        self.maxMembers = maxMembers
        self.rosterHash = rosterHash
        self.members = members
        self.titleKeyB64 = titleKeyB64
    }

    public func toRoster() -> GroupsV2Roster {
        GroupsV2Roster(
            groupID: groupID.trimmingCharacters(in: .whitespacesAndNewlines).lowercased(),
            epoch: epoch,
            revision: revision,
            members: members.sorted { $0.canonicalUserID < $1.canonicalUserID },
            maxMembers: maxMembers
        )
    }

    public func encodeRaw() -> Data {
        let sortedMembers = members.sorted { $0.canonicalUserID < $1.canonicalUserID }
        let membersArr: [CollabJsonValue] = sortedMembers.map {
            .object(["role": .string($0.role.rawValue), "user_id": .string($0.canonicalUserID)])
        }
        let root: CollabJsonValue = .object([
            "epoch": .int(Int64(epoch)),
            "group_id": .string(groupID.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()),
            "key_generation": .int(Int64(keyGeneration)),
            "max_members": .int(Int64(maxMembers)),
            "members": .array(membersArr),
            "revision": .int(Int64(revision)),
            "roster_hash": .string(rosterHash),
            "title_key_b64": titleKeyB64.map { .string($0) } ?? .null,
            "version": .int(Int64(version))
        ])
        return Data(root.canonicalJSONString.utf8)
    }

    public func encodeZlib() throws -> Data {
        let raw = encodeRaw()
        var stream = z_stream()
        var status = deflateInit_(&stream, Z_DEFAULT_COMPRESSION, ZLIB_VERSION, Int32(MemoryLayout<z_stream>.size))
        guard status == Z_OK else { throw GroupsV2ValidationError.invalidCompression }
        defer { deflateEnd(&stream) }

        var output = Data()
        let chunkSize = 4096
        var buffer = [UInt8](repeating: 0, count: chunkSize)
        let ok: Bool = raw.withUnsafeBytes { rawBuf in
            guard let base = rawBuf.bindMemory(to: Bytef.self).baseAddress else { return false }
            stream.next_in = UnsafeMutablePointer(mutating: base)
            stream.avail_in = uInt(raw.count)
            repeat {
                let produced: Int = buffer.withUnsafeMutableBytes { outBuf in
                    stream.next_out = outBuf.bindMemory(to: Bytef.self).baseAddress
                    stream.avail_out = uInt(chunkSize)
                    status = deflate(&stream, Z_FINISH)
                    return chunkSize - Int(stream.avail_out)
                }
                if produced > 0 { output.append(buffer, count: produced) }
            } while status == Z_OK
            return status == Z_STREAM_END
        }
        guard ok else { throw GroupsV2ValidationError.invalidCompression }
        return output
    }

    /// Decodes either raw UTF-8 JSON (starts with `'{'`) or RFC-1950 zlib bytes and verifies `roster_hash`.
    public static func decodeAndVerify(_ payload: Data) throws -> BootstrapRosterPacket {
        guard !payload.isEmpty else { throw GroupsV2ValidationError.invalidJSON }
        let rawBytes = payload[payload.startIndex] == 0x7B ? payload : try inflateZlibBounded(payload)
        guard let obj = (try? JSONSerialization.jsonObject(with: rawBytes)) as? [String: Any] else {
            throw GroupsV2ValidationError.invalidJSON
        }

        guard let version = (obj["version"] as? NSNumber)?.intValue else {
            throw GroupsV2ValidationError.invalidJSON
        }
        guard version == Self.version else {
            throw GroupsV2ValidationError.unsupportedVersion
        }
        guard
            let rawGroupID = obj["group_id"] as? String,
            let epoch = (obj["epoch"] as? NSNumber)?.intValue,
            let revision = (obj["revision"] as? NSNumber)?.intValue,
            let keyGen = (obj["key_generation"] as? NSNumber)?.intValue,
            let rosterHash = obj["roster_hash"] as? String
        else {
            throw GroupsV2ValidationError.invalidJSON
        }
        let groupID = rawGroupID.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let maxMembers = (obj["max_members"] as? NSNumber)?.intValue ?? GroupsV2Policy.maxGroupMembersDefault
        let titleKey = obj["title_key_b64"] as? String
        if let tk = titleKey {
            try groupsV2ValidateTitleKeyB64(tk)
        }
        guard GroupsV2Policy.isValidMemberLimit(maxMembers) else {
            throw GroupsV2ValidationError.groupCapacityExceeded
        }
        guard let rawMembers = obj["members"] as? [[String: Any]] else {
            throw GroupsV2ValidationError.invalidRoster
        }
        guard !rawMembers.isEmpty && rawMembers.count <= maxMembers else {
            throw GroupsV2ValidationError.groupCapacityExceeded
        }

        var seen: Set<String> = []
        var members: [GroupsV2Member] = []
        members.reserveCapacity(rawMembers.count)
        var ownerCount = 0
        for entry in rawMembers {
            guard let rawUID = entry["user_id"] as? String,
                let roleWire = entry["role"] as? String,
                let role = GroupsV2Role.fromWire(roleWire)
            else {
                throw GroupsV2ValidationError.invalidRoster
            }
            let uid = rawUID.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
            guard !uid.isEmpty && seen.insert(uid).inserted else {
                throw GroupsV2ValidationError.invalidRoster
            }
            if role == .owner { ownerCount += 1 }
            members.append(GroupsV2Member(userID: uid, role: role))
        }
        guard ownerCount == 1 else {
            throw GroupsV2ValidationError.invalidRoster
        }

        let computedHash = GroupsV2RosterHash.compute(
            groupID: groupID,
            epoch: epoch,
            revision: revision,
            members: members
        )
        guard computedHash == rosterHash else {
            throw GroupsV2ValidationError.rosterHashMismatch
        }

        return BootstrapRosterPacket(
            version: version,
            groupID: groupID,
            epoch: epoch,
            revision: revision,
            keyGeneration: keyGen,
            maxMembers: maxMembers,
            rosterHash: rosterHash,
            members: members.sorted { $0.canonicalUserID < $1.canonicalUserID },
            titleKeyB64: titleKey
        )
    }

    private static func inflateZlibBounded(_ compressed: Data) throws -> Data {
        guard !compressed.isEmpty else { throw GroupsV2ValidationError.invalidCompression }
        var stream = z_stream()
        var status = inflateInit_(&stream, ZLIB_VERSION, Int32(MemoryLayout<z_stream>.size))
        guard status == Z_OK else { throw GroupsV2ValidationError.invalidCompression }
        defer { inflateEnd(&stream) }

        var output = Data()
        let chunkSize = 4096
        var buffer = [UInt8](repeating: 0, count: chunkSize)
        var overflowed = false
        let ok: Bool = compressed.withUnsafeBytes { rawBuf in
            guard let base = rawBuf.bindMemory(to: Bytef.self).baseAddress else { return false }
            stream.next_in = UnsafeMutablePointer(mutating: base)
            stream.avail_in = uInt(compressed.count)
            repeat {
                let produced: Int = buffer.withUnsafeMutableBytes { outBuf in
                    stream.next_out = outBuf.bindMemory(to: Bytef.self).baseAddress
                    stream.avail_out = uInt(chunkSize)
                    status = inflate(&stream, Z_NO_FLUSH)
                    return chunkSize - Int(stream.avail_out)
                }
                if produced > 0 {
                    if output.count + produced > maxDecompressedBytes {
                        overflowed = true
                        return false
                    }
                    output.append(buffer, count: produced)
                }
            } while status == Z_OK
            return status == Z_STREAM_END
        }
        guard ok && !overflowed else { throw GroupsV2ValidationError.invalidCompression }
        return output
    }
}

func groupsV2ValidateTitleKeyB64(_ b64: String) throws {
    guard let decoded = Data(base64Encoded: b64), decoded.count == CompactGroupControl.titleKeyBytes else {
        throw GroupsV2ValidationError.invalidTitleKey
    }
}
