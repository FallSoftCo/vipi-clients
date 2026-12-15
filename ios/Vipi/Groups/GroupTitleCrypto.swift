import CryptoKit
import Foundation

struct GroupTitleKeyRecord: Codable, Equatable {
    let epoch: Int
    let key: Data
}

struct GroupInviteTitlePackage: Codable {
    let group_id: UUID
    let epoch: Int
    let title: String
    let title_key: Data
}

enum GroupTitleCrypto {
    static func newKey() -> Data {
        SymmetricKey(size: .bits256).withUnsafeBytes { Data($0) }
    }

    static func encrypt(_ title: String, keyData: Data) throws -> Data {
        guard keyData.count == 32 else { throw GroupsFailure.invalidMessage }
        let key = SymmetricKey(data: keyData)
        let sealed = try AES.GCM.seal(Data(title.utf8), using: key)
        guard let combined = sealed.combined else { throw GroupsFailure.invalidMessage }
        return combined
    }

    static func decrypt(_ combined: Data, keyData: Data) -> String? {
        guard keyData.count == 32, combined.count >= 29,
            let box = try? AES.GCM.SealedBox(combined: combined),
            let clear = try? AES.GCM.open(box, using: SymmetricKey(data: keyData)),
            let title = try? GroupSelection.name(String(decoding: clear, as: UTF8.self))
        else { return nil }
        return title
    }

    static func saveKey(_ keyData: Data, epoch: Int, for group: UUID, in vault: MessageVault) throws {
        try vault.transaction {
            try saveKeyInTransaction(keyData, epoch: epoch, for: group, in: vault)
        }
    }

    static func saveKeyInTransaction(_ keyData: Data, epoch: Int, for group: UUID, in vault: MessageVault) throws {
        guard keyData.count == 32, epoch >= 1 else { throw GroupsFailure.invalidMessage }
        let id = group.uuidString.lowercased()
        if let existing = try loadRecordInTransaction(for: group, in: vault), existing.epoch > epoch {
            return
        }
        try vault.put("group-title-key", id, JSONEncoder().encode(GroupTitleKeyRecord(epoch: epoch, key: keyData)))
    }

    static func loadRecord(for group: UUID, in vault: MessageVault) throws -> GroupTitleKeyRecord? {
        try vault.readTransaction { try loadRecordInTransaction(for: group, in: vault) }
    }

    static func loadRecordInTransaction(for group: UUID, in vault: MessageVault) throws -> GroupTitleKeyRecord? {
        guard let data = try vault.get("group-title-key", group.uuidString.lowercased()) else { return nil }
        return try JSONDecoder().decode(GroupTitleKeyRecord.self, from: data)
    }

    static func resolve(_ group: inout GroupSnapshot, in vault: MessageVault) {
        if let enc = group.encrypted_title,
            let record = try? loadRecord(for: group.id, in: vault),
            let decrypted = decrypt(enc, keyData: record.key)
        {
            group.title = decrypted
        }
    }

    static func resolveInTransaction(_ group: inout GroupSnapshot, in vault: MessageVault) {
        if let enc = group.encrypted_title,
            let record = try? loadRecordInTransaction(for: group.id, in: vault),
            let decrypted = decrypt(enc, keyData: record.key)
        {
            group.title = decrypted
        }
    }
}
