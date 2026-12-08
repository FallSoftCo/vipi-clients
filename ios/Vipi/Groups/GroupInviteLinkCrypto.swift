import CryptoKit
import Foundation
import Security

struct GroupInviteLinkPreviewPackage: Codable, Equatable, Sendable {
    let group_id: UUID
    let epoch: Int
    let title: String
    let title_key: Data?
}

struct StoredGroupInviteLink: Codable, Equatable, Sendable {
    let id: UUID
    let group_id: UUID
    let token: String
    let expires_at: String
}

/// Split-key zero-knowledge cryptography for revocable group invite links.
///
/// Mirrors Android's `GroupInviteLinkCrypto` byte-for-byte so links created on either platform
/// decrypt seamlessly on the other while the server never sees the bearer secret or group title.
enum GroupInviteLinkCrypto {
    private static let claimDomain = "vipi-group-invite-claim-v1:"
    private static let previewDomain = "vipi-group-invite-preview-v1:"
    private static let vaultTable = "group-invite-link"

    static func generateToken() throws -> String {
        var raw = Data(count: 32)
        let status = raw.withUnsafeMutableBytes { buf in
            SecRandomCopyBytes(kSecRandomDefault, 32, buf.baseAddress!)
        }
        guard status == errSecSuccess else { throw GroupsFailure.invalidMessage }
        return base64URLNoPadding(raw)
    }

    static func claimToken(for linkToken: String) -> String {
        let digest = SHA256.hash(data: Data((claimDomain + linkToken).utf8))
        return base64URLNoPadding(Data(digest))
    }

    static func claimTokenHashHex(for claimToken: String) -> String {
        let digest = SHA256.hash(data: Data(claimToken.utf8))
        return digest.map { String(format: "%02x", $0) }.joined()
    }

    static func previewKey(for linkToken: String) -> SymmetricKey {
        let digest = SHA256.hash(data: Data((previewDomain + linkToken).utf8))
        return SymmetricKey(data: Data(digest))
    }

    static func encryptPreview(
        groupID: UUID, epoch: Int, title: String, titleKey: Data?, linkToken: String
    ) throws -> Data {
        let cleanTitle = try GroupSelection.name(title)
        if let titleKey { guard titleKey.count == 32 else { throw GroupsFailure.invalidMessage } }
        let pkg = GroupInviteLinkPreviewPackage(
            group_id: groupID, epoch: epoch, title: cleanTitle, title_key: titleKey)
        let plaintext = try JSONEncoder().encode(pkg)
        let sealed = try AES.GCM.seal(plaintext, using: previewKey(for: linkToken))
        guard let combined = sealed.combined else { throw GroupsFailure.invalidMessage }
        return combined
    }

    static func decryptPreview(_ combined: Data, linkToken: String) -> GroupInviteLinkPreviewPackage? {
        guard combined.count >= 29,
            let box = try? AES.GCM.SealedBox(combined: combined),
            let clear = try? AES.GCM.open(box, using: previewKey(for: linkToken)),
            let pkg = try? JSONDecoder().decode(GroupInviteLinkPreviewPackage.self, from: clear),
            let cleanTitle = try? GroupSelection.name(pkg.title)
        else { return nil }
        let key = pkg.title_key.flatMap { $0.count == 32 ? $0 : nil }
        return GroupInviteLinkPreviewPackage(
            group_id: pkg.group_id, epoch: pkg.epoch, title: cleanTitle, title_key: key)
    }

    static func saveStoredLink(_ record: StoredGroupInviteLink, in vault: MessageVault) throws {
        try vault.transaction {
            try vault.put(vaultTable, record.group_id.uuidString.lowercased(), JSONEncoder().encode(record))
        }
    }

    static func loadStoredLink(for groupID: UUID, in vault: MessageVault) throws -> StoredGroupInviteLink? {
        try vault.transaction {
            guard let data = try vault.get(vaultTable, groupID.uuidString.lowercased()) else { return nil }
            return try? JSONDecoder().decode(StoredGroupInviteLink.self, from: data)
        }
    }

    static func removeStoredLink(for groupID: UUID, in vault: MessageVault) throws {
        try vault.transaction {
            try vault.remove(vaultTable, groupID.uuidString.lowercased())
        }
    }

    private static func base64URLNoPadding(_ data: Data) -> String {
        data.base64EncodedString()
            .replacingOccurrences(of: "+", with: "-")
            .replacingOccurrences(of: "/", with: "_")
            .replacingOccurrences(of: "=", with: "")
    }
}
