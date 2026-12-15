import Foundation
import Security

struct InvitationContinuation: Codable, Equatable, Sendable {
    enum Kind: String, Codable, Equatable, Sendable {
        case friend
        case group
    }

    let id: UUID
    let token: String
    var owner: String?
    var kind: Kind

    init(id: UUID, token: String, owner: String? = nil, kind: Kind = .friend) {
        self.id = id
        self.token = token
        self.owner = owner
        self.kind = kind
    }

    private enum CodingKeys: String, CodingKey { case id, token, owner, kind }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(UUID.self, forKey: .id)
        token = try c.decode(String.self, forKey: .token)
        owner = try c.decodeIfPresent(String.self, forKey: .owner)
        kind = try c.decodeIfPresent(Kind.self, forKey: .kind) ?? .friend
    }

    static let prefix = "https://api.mambovipi.app/invite/join/"
    static let groupPrefix = "https://api.mambovipi.app/invite/group/"
    static let customGroupPrefix = "co.fallsoft.vipi://invite/group/"

    static func isValidToken(_ token: String) -> Bool {
        let alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_".utf8
        return token.utf8.count == 43 && token.utf8.allSatisfy(alphabet.contains)
    }

    static func token(in url: URL) -> String? {
        let raw = url.absoluteString
        guard raw.hasPrefix(prefix) else { return nil }
        let token = String(raw.dropFirst(prefix.count))
        return isValidToken(token) ? token : nil
    }

    static func groupToken(in url: URL) -> String? {
        let raw = url.absoluteString
        let candidate: String
        if raw.hasPrefix(groupPrefix) {
            candidate = String(raw.dropFirst(groupPrefix.count))
        } else if raw.hasPrefix(customGroupPrefix) {
            candidate = String(raw.dropFirst(customGroupPrefix.count))
        } else {
            return nil
        }
        return isValidToken(candidate) ? candidate : nil
    }

    static func groupURL(token: String) -> URL? {
        guard isValidToken(token) else { return nil }
        return URL(string: groupPrefix + token)
    }
}

/// The shared container carries only a receipt ID. The Clip writes to its own
/// default Keychain group. The parent can read that group, while the Clip has
/// no access to any group used for authentication or message encryption.
enum ClipInvitationHandoff {
    static let group = "group.co.fallsoft.vipi.invitation"
    private static let service = "co.fallsoft.vipi.Clip.invitation"
    private static let receiptName = "saved-invitation"
    private static let groupPayloadPrefix = "group:"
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

    static func save(token: String, kind: InvitationContinuation.Kind = .friend) throws {
        guard InvitationContinuation.isValidToken(token) else { throw Failure.unavailable }
        let url = try recordURL()
        let previous = try? String(contentsOf: url, encoding: .utf8)
        let id = UUID()
        let storedValue = kind == .group ? groupPayloadPrefix + token : token
        var item = query(id)
        item[kSecValueData as String] = Data(storedValue.utf8)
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
            let data = result as? Data, let raw = String(data: data, encoding: .utf8)
        else { throw Failure.unavailable }
        if raw.hasPrefix(groupPayloadPrefix) {
            let token = String(raw.dropFirst(groupPayloadPrefix.count))
            guard InvitationContinuation.isValidToken(token) else { throw Failure.unavailable }
            return .init(id: id, token: token, kind: .group)
        }
        guard InvitationContinuation.isValidToken(raw) else { throw Failure.unavailable }
        return .init(id: id, token: raw, kind: .friend)
    }

    static func consume(_ id: UUID) throws {
        let url = try recordURL()
        guard try String(contentsOf: url, encoding: .utf8) == id.uuidString else { return }
        try FileManager.default.removeItem(at: url)
        SecItemDelete(query(id) as CFDictionary)
    }

    static func wipeAll() {
        if let url = try? recordURL() {
            if let raw = try? String(contentsOf: url, encoding: .utf8), let id = UUID(uuidString: raw) {
                SecItemDelete(query(id) as CFDictionary)
            }
            try? FileManager.default.removeItem(at: url)
        }
        let allItems: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrSynchronizable as String: false
        ]
        SecItemDelete(allItems as CFDictionary)
    }
}
