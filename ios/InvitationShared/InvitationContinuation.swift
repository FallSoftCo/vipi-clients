import Foundation
import Security

struct InvitationContinuation: Codable, Equatable {
    let id: UUID
    let token: String
    var owner: String?

    static let prefix = "https://api.mambovipi.app/invite/join/"

    static func token(in url: URL) -> String? {
        let raw = url.absoluteString
        guard raw.hasPrefix(prefix) else { return nil }
        let token = String(raw.dropFirst(prefix.count))
        let alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_".utf8
        guard token.utf8.count == 43, token.utf8.allSatisfy(alphabet.contains) else { return nil }
        return token
    }
}

/// The shared container carries only a receipt ID. The Clip writes to its own
/// default Keychain group. The parent can read that group, while the Clip has
/// no access to any group used for authentication or message encryption.
enum ClipInvitationHandoff {
    static let group = "group.co.fallsoft.vipi.invitation"
    private static let service = "co.fallsoft.vipi.Clip.invitation"
    private static let receiptName = "saved-invitation"
    enum Failure: Error { case unavailable }

    private static func recordURL() throws -> URL {
        guard let container = FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: group)
        else { throw Failure.unavailable }
        return container.appendingPathComponent(receiptName)
    }

    private static func query(_ id: UUID) -> [String: Any] {
        [
            kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: service,
            kSecAttrAccount as String: id.uuidString, kSecAttrSynchronizable as String: false
        ]
    }

    static func save(token: String) throws {
        let url = try recordURL()
        let previous = try? String(contentsOf: url, encoding: .utf8)
        let id = UUID()
        var item = query(id)
        item[kSecValueData as String] = Data(token.utf8)
        item[kSecAttrAccessible as String] = kSecAttrAccessibleWhenUnlockedThisDeviceOnly
        guard SecItemAdd(item as CFDictionary, nil) == errSecSuccess else { throw Failure.unavailable }
        do {
            try Data(id.uuidString.utf8).write(to: url, options: [.atomic, .completeFileProtection])
        } catch {
            SecItemDelete(query(id) as CFDictionary)
            throw error
        }
        if let previous, let old = UUID(uuidString: previous) { SecItemDelete(query(old) as CFDictionary) }
    }

    static func read() throws -> InvitationContinuation? {
        let url = try recordURL()
        guard FileManager.default.fileExists(atPath: url.path) else { return nil }
        guard let id = UUID(uuidString: try String(contentsOf: url, encoding: .utf8)) else { throw Failure.unavailable }
        var request = query(id)
        request[kSecReturnData as String] = true
        var result: CFTypeRef?
        guard SecItemCopyMatching(request as CFDictionary, &result) == errSecSuccess,
            let data = result as? Data, let token = String(data: data, encoding: .utf8),
            let link = URL(string: InvitationContinuation.prefix + token),
            InvitationContinuation.token(in: link) == token
        else { throw Failure.unavailable }
        return .init(id: id, token: token)
    }

    static func consume(_ id: UUID) throws {
        let url = try recordURL()
        guard try String(contentsOf: url, encoding: .utf8) == id.uuidString else { return }
        try FileManager.default.removeItem(at: url)
        SecItemDelete(query(id) as CFDictionary)
    }
}
