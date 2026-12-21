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
    static let customFriendPrefix = "co.fallsoft.vipi://invite/join/"
    static let customGroupPrefix = "co.fallsoft.vipi://invite/group/"

    static func isValidToken(_ token: String) -> Bool {
        let alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_".utf8
        return token.utf8.count == 43 && token.utf8.allSatisfy(alphabet.contains)
    }

    private static func extractPathToken(from url: URL, httpsPrefix: String, customPrefix: String) -> String? {
        guard url.absoluteString.utf8.count <= 2048,
            let parts = URLComponents(url: url, resolvingAgainstBaseURL: false),
            parts.user == nil, parts.password == nil,
            let scheme = parts.scheme?.lowercased(),
            let host = parts.host?.lowercased()
        else { return nil }

        let pathPrefix: String
        switch (scheme, host) {
        case ("https", "api.mambovipi.app"):
            guard parts.port == nil || parts.port == 443 else { return nil }
            pathPrefix = httpsPrefix
        case ("co.fallsoft.vipi", "invite"):
            guard parts.port == nil else { return nil }
            pathPrefix = customPrefix
        default:
            return nil
        }

        let rawPath = parts.percentEncodedPath
        guard rawPath.hasPrefix(pathPrefix) else { return nil }
        var candidate = String(rawPath.dropFirst(pathPrefix.count))
        if candidate.hasSuffix("/") {
            candidate.removeLast()
        }
        guard !candidate.contains("/") else { return nil }
        return isValidToken(candidate) ? candidate : nil
    }

    static func token(in url: URL) -> String? {
        extractPathToken(from: url, httpsPrefix: "/invite/join/", customPrefix: "/join/")
    }

    static func groupToken(in url: URL) -> String? {
        extractPathToken(from: url, httpsPrefix: "/invite/group/", customPrefix: "/group/")
    }

    static func isInviteEndpoint(_ url: URL) -> Bool {
        guard let parts = URLComponents(url: url, resolvingAgainstBaseURL: false),
            let scheme = parts.scheme?.lowercased(),
            let host = parts.host?.lowercased()
        else { return false }
        switch (scheme, host) {
        case ("https", "api.mambovipi.app"):
            return parts.path == "/invite" || parts.path.hasPrefix("/invite/")
        case ("co.fallsoft.vipi", "invite"):
            return true
        default:
            return false
        }
    }

    static func groupURL(token: String) -> URL? {
        guard isValidToken(token) else { return nil }
        return URL(string: groupPrefix + token)
    }

    struct ClipReceiveState: Equatable, Sendable {
        var token: String?
        var kind: Kind
        var invalidLink: Bool
        var saved: Bool
        var failed: Bool
        var showStore: Bool
    }

    static func resolveClipReceive(url: URL?, current: ClipReceiveState) -> ClipReceiveState {
        guard let url else { return current }
        let incomingGroup = groupToken(in: url)
        let incomingFriend = incomingGroup == nil ? token(in: url) : nil
        let incomingToken = incomingGroup ?? incomingFriend
        let incomingKind: Kind = incomingGroup != nil ? .group : .friend
        let incomingInvalid = incomingToken == nil && isInviteEndpoint(url)
        if current.token != incomingToken || current.kind != incomingKind || current.invalidLink != incomingInvalid {
            return ClipReceiveState(
                token: incomingToken,
                kind: incomingKind,
                invalidLink: incomingInvalid,
                saved: false,
                failed: false,
                showStore: false
            )
        }
        return current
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
    enum ReadError: Error, Equatable, Sendable {
        case locked
        case corruptOrMissing
    }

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

    private static func isProtectedDataError(_ error: Error) -> Bool {
        let nsError = error as NSError
        if nsError.domain == NSCocoaErrorDomain && nsError.code == NSFileReadNoPermissionError {
            return true
        }
        if nsError.domain == NSPOSIXErrorDomain && (nsError.code == EPERM || nsError.code == EACCES) {
            return true
        }
        if let underlying = nsError.userInfo[NSUnderlyingErrorKey] as? Error {
            return isProtectedDataError(underlying)
        }
        return false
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
            var mutableURL = url
            var resourceValues = URLResourceValues()
            resourceValues.isExcludedFromBackup = true
            try? mutableURL.setResourceValues(resourceValues)
        } catch {
            SecItemDelete(query(id) as CFDictionary)
            throw error
        }
        if let previous, let old = UUID(uuidString: previous) { SecItemDelete(query(old) as CFDictionary) }
    }

    static func read() throws -> InvitationContinuation? {
        let url: URL
        do {
            url = try recordURL()
        } catch {
            // If the shared App Group container is temporarily unavailable, preserve any pending receipt.
            throw ReadError.locked
        }
        return try read(
            receiptURL: url,
            readKeychain: { id in
                var request = query(id)
                request[kSecReturnData as String] = true
                var result: CFTypeRef?
                let status = SecItemCopyMatching(request as CFDictionary, &result)
                return (status, result as? Data)
            },
            deleteKeychain: { id in
                SecItemDelete(query(id) as CFDictionary)
            }
        )
    }

    static func read(
        receiptURL url: URL,
        readKeychain: (UUID) -> (OSStatus, Data?),
        deleteKeychain: (UUID) -> Void
    ) throws -> InvitationContinuation? {
        guard FileManager.default.fileExists(atPath: url.path) else { return nil }
        let rawReceipt: String
        do {
            rawReceipt = try String(contentsOf: url, encoding: .utf8)
        } catch let error as CocoaError where error.code == .fileReadNoSuchFile {
            return nil
        } catch {
            if isProtectedDataError(error) {
                throw ReadError.locked
            }
            try? FileManager.default.removeItem(at: url)
            throw ReadError.corruptOrMissing
        }
        guard let id = UUID(uuidString: rawReceipt.trimmingCharacters(in: .whitespacesAndNewlines)) else {
            try? FileManager.default.removeItem(at: url)
            throw ReadError.corruptOrMissing
        }
        let (status, data) = readKeychain(id)
        if status == errSecInteractionNotAllowed || status == errSecNotAvailable {
            throw ReadError.locked
        }
        guard status == errSecSuccess, let data, let raw = String(data: data, encoding: .utf8) else {
            // Orphaned or permanently corrupt receipt: wipe both sides so recovery never loops forever.
            try? FileManager.default.removeItem(at: url)
            deleteKeychain(id)
            throw ReadError.corruptOrMissing
        }
        if raw.hasPrefix(groupPayloadPrefix) {
            let token = String(raw.dropFirst(groupPayloadPrefix.count))
            guard InvitationContinuation.isValidToken(token) else {
                try? FileManager.default.removeItem(at: url)
                deleteKeychain(id)
                throw ReadError.corruptOrMissing
            }
            return .init(id: id, token: token, kind: .group)
        }
        guard InvitationContinuation.isValidToken(raw) else {
            try? FileManager.default.removeItem(at: url)
            deleteKeychain(id)
            throw ReadError.corruptOrMissing
        }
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
