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
        guard url.absoluteString.utf8.count <= 2048,
            let parts = URLComponents(url: url, resolvingAgainstBaseURL: false),
            parts.user == nil, parts.password == nil,
            let scheme = parts.scheme?.lowercased(),
            let host = parts.host?.lowercased()
        else { return false }
        switch (scheme, host) {
        case ("https", "api.mambovipi.app"):
            guard parts.port == nil || parts.port == 443 else { return false }
            let path = parts.percentEncodedPath
            return path == "/invite" || path.hasPrefix("/invite/")
        case ("co.fallsoft.vipi", "invite"):
            guard parts.port == nil else { return false }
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

    static func resolveClipReceive(
        url: URL?,
        current: ClipReceiveState,
        persisted: InvitationContinuation? = nil
    ) -> ClipReceiveState {
        guard let url else { return current }
        let incomingGroup = groupToken(in: url)
        let incomingFriend = incomingGroup == nil ? token(in: url) : nil
        let incomingToken = incomingGroup ?? incomingFriend
        let incomingKind: Kind = incomingGroup != nil ? .group : .friend
        let incomingInvalid = incomingToken == nil && isInviteEndpoint(url)

        // Ignore unrelated non-invite URLs when a valid invitation is already loaded or saved.
        if incomingToken == nil && !incomingInvalid && current.token != nil {
            return current
        }

        let matchesPersisted =
            incomingToken != nil && persisted?.token == incomingToken && persisted?.kind == incomingKind
        if current.token != incomingToken || current.kind != incomingKind
            || current.invalidLink != incomingInvalid || (matchesPersisted && !current.saved)
        {
            return ClipReceiveState(
                token: incomingToken,
                kind: incomingKind,
                invalidLink: incomingInvalid,
                saved: matchesPersisted,
                failed: false,
                showStore: false
            )
        }
        return current
    }
}

/// The shared container carries only a receipt ID. The Clip and full app share
/// the invitation-only App Group Keychain access group (`group.co.fallsoft.vipi.invitation`)
/// so the Clip never accesses any authentication or message-encryption Keychain group.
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

    private static func query(_ id: UUID, accessGroup: String? = group) -> [String: Any] {
        var dict: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: service,
            kSecAttrAccount as String: id.uuidString, kSecAttrSynchronizable as String: false
        ]
        if let accessGroup {
            dict[kSecAttrAccessGroup as String] = accessGroup
        }
        return dict
    }

    private static func deleteKeychainEntry(_ id: UUID) {
        SecItemDelete(query(id, accessGroup: group) as CFDictionary)
        // Also clear any legacy item written before explicit shared access-group pinning.
        SecItemDelete(query(id, accessGroup: nil) as CFDictionary)
    }

    private static func readKeychainEntry(_ id: UUID) -> (OSStatus, Data?) {
        var request = query(id, accessGroup: group)
        request[kSecReturnData as String] = true
        var result: CFTypeRef?
        let status = SecItemCopyMatching(request as CFDictionary, &result)
        if status != errSecItemNotFound && status != errSecMissingEntitlement {
            return (status, result as? Data)
        }
        // Fallback for Simulator or any in-flight invite saved in the target's default group.
        var legacyRequest = query(id, accessGroup: nil)
        legacyRequest[kSecReturnData as String] = true
        var legacyResult: CFTypeRef?
        let legacyStatus = SecItemCopyMatching(legacyRequest as CFDictionary, &legacyResult)
        return (legacyStatus, legacyResult as? Data)
    }

    private static func parseReceiptUUID(_ raw: String?) -> UUID? {
        guard let trimmed = raw?.trimmingCharacters(in: .whitespacesAndNewlines), !trimmed.isEmpty else {
            return nil
        }
        return UUID(uuidString: trimmed)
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
        var item = query(id, accessGroup: group)
        item[kSecValueData as String] = Data(storedValue.utf8)
        item[kSecAttrAccessible as String] = kSecAttrAccessibleWhenUnlockedThisDeviceOnly
        var addStatus = SecItemAdd(item as CFDictionary, nil)
        if addStatus == errSecMissingEntitlement {
            var fallback = query(id, accessGroup: nil)
            fallback[kSecValueData as String] = Data(storedValue.utf8)
            fallback[kSecAttrAccessible as String] = kSecAttrAccessibleWhenUnlockedThisDeviceOnly
            addStatus = SecItemAdd(fallback as CFDictionary, nil)
        }
        guard addStatus == errSecSuccess else { throw Failure.unavailable }
        do {
            try Data(id.uuidString.utf8).write(to: url, options: [.atomic, .completeFileProtection])
            var mutableURL = url
            var resourceValues = URLResourceValues()
            resourceValues.isExcludedFromBackup = true
            try? mutableURL.setResourceValues(resourceValues)
        } catch {
            deleteKeychainEntry(id)
            throw error
        }
        if let old = parseReceiptUUID(previous) { deleteKeychainEntry(old) }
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
            readKeychain: readKeychainEntry,
            deleteKeychain: deleteKeychainEntry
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
        guard let currentID = parseReceiptUUID(try String(contentsOf: url, encoding: .utf8)), currentID == id else {
            return
        }
        try FileManager.default.removeItem(at: url)
        deleteKeychainEntry(id)
    }

    static func wipeAll() {
        if let url = try? recordURL() {
            if let id = parseReceiptUUID(try? String(contentsOf: url, encoding: .utf8)) {
                deleteKeychainEntry(id)
            }
            try? FileManager.default.removeItem(at: url)
        }
        for accessGroup: String? in [group, nil] {
            var allItems: [String: Any] = [
                kSecClass as String: kSecClassGenericPassword,
                kSecAttrService as String: service,
                kSecAttrSynchronizable as String: false
            ]
            if let accessGroup {
                allItems[kSecAttrAccessGroup as String] = accessGroup
            }
            SecItemDelete(allItems as CFDictionary)
        }
    }
}
