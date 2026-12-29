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
    var inviterName: String?

    init(id: UUID, token: String, owner: String? = nil, kind: Kind = .friend, inviterName: String? = nil) {
        self.id = id
        self.token = token
        self.owner = owner
        self.kind = kind
        self.inviterName = Self.sanitizeInviterName(inviterName)
    }

    private enum CodingKeys: String, CodingKey { case id, token, owner, kind, inviterName }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(UUID.self, forKey: .id)
        token = try c.decode(String.self, forKey: .token)
        owner = try c.decodeIfPresent(String.self, forKey: .owner)
        kind = try c.decodeIfPresent(Kind.self, forKey: .kind) ?? .friend
        inviterName = Self.sanitizeInviterName(try c.decodeIfPresent(String.self, forKey: .inviterName))
    }

    static let prefix = "https://api.mambovipi.app/invite/join/"
    static let groupPrefix = "https://api.mambovipi.app/invite/group/"
    static let customFriendPrefix = "co.fallsoft.vipi://invite/join/"
    static let customGroupPrefix = "co.fallsoft.vipi://invite/group/"
    static let maxInviterNameLength = 24
    static let inviterFragmentAllowedChars = CharacterSet.urlQueryAllowed
        .subtracting(CharacterSet(charactersIn: "&=+#"))

    /// Strips control/newline/format characters, collapses whitespace to single spaces,
    /// and caps to 24 visible characters so untrusted URL hints remain safe single-line labels.
    static func sanitizeInviterName(_ raw: String?) -> String? {
        guard let raw else { return nil }
        var cleanedScalars: [Unicode.Scalar] = []
        var pendingSpace = false
        for scalar in raw.unicodeScalars {
            let props = scalar.properties
            if props.generalCategory == .control
                || props.generalCategory == .lineSeparator
                || props.generalCategory == .paragraphSeparator
                || props.generalCategory == .format
                || CharacterSet.whitespacesAndNewlines.contains(scalar)
            {
                if !cleanedScalars.isEmpty { pendingSpace = true }
                continue
            }
            if pendingSpace {
                cleanedScalars.append(" ")
                pendingSpace = false
            }
            cleanedScalars.append(scalar)
        }
        let singleLine = String(String.UnicodeScalarView(cleanedScalars))
            .trimmingCharacters(in: .whitespacesAndNewlines)
        guard !singleLine.isEmpty else { return nil }
        let capped = String(singleLine.prefix(maxInviterNameLength))
            .trimmingCharacters(in: .whitespacesAndNewlines)
        return capped.isEmpty ? nil : capped
    }

    private static let reservedUsernames: Set<String> = [
        "vipi", "vbot", "bot", "admin", "administrator",
        "support", "security", "fallsoft", "mambovipi", "system",
        "join", "group"
    ]

    private static func hasPathTraversal(_ percentEncodedPath: String) -> Bool {
        let lower = percentEncodedPath.lowercased()
        if lower.contains("%2e") || lower.contains("..") { return true }
        let segments = percentEncodedPath.split(separator: "/", omittingEmptySubsequences: false)
        return segments.contains { $0 == "." || $0 == ".." }
    }

    private static func isValidUsernameInviteEndpoint(_ url: URL) -> Bool {
        guard url.absoluteString.utf8.count <= 2048,
            let parts = URLComponents(url: url, resolvingAgainstBaseURL: false),
            parts.user == nil, parts.password == nil, parts.port == nil,
            !hasPathTraversal(parts.percentEncodedPath)
        else { return false }
        let prefix: String
        switch (parts.scheme?.lowercased(), parts.host?.lowercased()) {
        case ("https", "api.mambovipi.app"), ("https", "mambovipi.app"): prefix = "/invite/"
        case ("co.fallsoft.vipi", "invite"): prefix = "/"
        default: return false
        }
        guard parts.percentEncodedPath.hasPrefix(prefix) else { return false }
        var raw = String(parts.percentEncodedPath.dropFirst(prefix.count))
        if raw.hasSuffix("/") { raw.removeLast() }
        guard !raw.contains("/") else { return false }
        let name = raw.lowercased()
        return name.range(of: "^[a-z][a-z0-9_]{2,23}$", options: .regularExpression) != nil
            && !reservedUsernames.contains(name)
    }

    /// Reads the privacy-preserving `#from=<name>` HTTP fragment (falling back to `?from=`)
    /// strictly on validated invite URLs.
    static func inviterName(in url: URL) -> String? {
        guard url.absoluteString.utf8.count <= 2048,
            token(in: url) != nil || groupToken(in: url) != nil || isValidUsernameInviteEndpoint(url),
            let parts = URLComponents(url: url, resolvingAgainstBaseURL: false)
        else { return nil }
        if let rawFragment = parts.percentEncodedFragment, !rawFragment.isEmpty {
            for pair in rawFragment.split(separator: "&") {
                let kv = pair.split(separator: "=", maxSplits: 1, omittingEmptySubsequences: false)
                guard kv.count == 2, kv[0].lowercased() == "from" else { continue }
                let rawVal = String(kv[1]).replacingOccurrences(of: "+", with: " ")
                let decoded = rawVal.removingPercentEncoding ?? rawVal
                if let sanitized = sanitizeInviterName(decoded) {
                    return sanitized
                }
            }
        }
        if let queryValue = parts.queryItems?.first(where: { $0.name.lowercased() == "from" })?.value {
            return sanitizeInviterName(queryValue)
        }
        return nil
    }

    /// Appends `#from=<url-encoded-name>` as a client-only fragment (never transmitted to servers).
    static func appendingInviterFragment(to url: URL, name: String?) -> URL {
        guard let sanitized = sanitizeInviterName(name),
            let encoded = sanitized.addingPercentEncoding(withAllowedCharacters: inviterFragmentAllowedChars),
            var parts = URLComponents(url: url, resolvingAgainstBaseURL: false)
        else { return url }
        let entry = "from=\(encoded)"
        if let existing = parts.percentEncodedFragment, !existing.isEmpty {
            let kept = existing.split(separator: "&").filter { segment in
                let key = segment.split(separator: "=", maxSplits: 1).first
                return key?.lowercased() != "from"
            }.map(String.init)
            parts.percentEncodedFragment = (kept + [entry]).joined(separator: "&")
        } else {
            parts.percentEncodedFragment = entry
        }
        return parts.url ?? url
    }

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
        case ("https", "api.mambovipi.app"), ("https", "mambovipi.app"):
            guard parts.port == nil || parts.port == 443 else { return nil }
            pathPrefix = httpsPrefix
        case ("co.fallsoft.vipi", "invite"):
            guard parts.port == nil else { return nil }
            pathPrefix = customPrefix
        default:
            return nil
        }

        let rawPath = parts.percentEncodedPath
        guard !hasPathTraversal(rawPath), rawPath.hasPrefix(pathPrefix) else { return nil }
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
        case ("https", "api.mambovipi.app"), ("https", "mambovipi.app"):
            guard parts.port == nil || parts.port == 443 else { return false }
            let path = parts.percentEncodedPath
            guard !hasPathTraversal(path) else { return false }
            return path == "/invite" || path.hasPrefix("/invite/")
        case ("co.fallsoft.vipi", "invite"):
            guard parts.port == nil, !hasPathTraversal(parts.percentEncodedPath) else { return false }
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
        var inviterName: String? = nil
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
        let incomingInviter = incomingToken != nil ? inviterName(in: url) : nil
        let incomingInvalid = incomingToken == nil && isInviteEndpoint(url)

        // Ignore unrelated non-invite URLs when a valid invitation is already loaded or saved.
        if incomingToken == nil && !incomingInvalid && current.token != nil {
            return current
        }

        let matchesPersisted =
            incomingToken != nil && persisted?.token == incomingToken && persisted?.kind == incomingKind
        let resolvedInviter =
            incomingToken != nil
            ? (incomingInviter ?? (matchesPersisted ? persisted?.inviterName : nil))
            : nil
        if current.token != incomingToken || current.kind != incomingKind
            || current.inviterName != resolvedInviter
            || current.invalidLink != incomingInvalid || (matchesPersisted && !current.saved)
        {
            return ClipReceiveState(
                token: incomingToken,
                kind: incomingKind,
                inviterName: resolvedInviter,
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
    private static let inviterPayloadSeparator = "#from="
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

    static func save(
        token: String,
        kind: InvitationContinuation.Kind = .friend,
        inviterName: String? = nil
    ) throws {
        guard InvitationContinuation.isValidToken(token) else { throw Failure.unavailable }
        let url = try recordURL()
        let previous = try? String(contentsOf: url, encoding: .utf8)
        let id = UUID()
        var storedValue = kind == .group ? groupPayloadPrefix + token : token
        if let cleanName = InvitationContinuation.sanitizeInviterName(inviterName),
            let encoded = cleanName.addingPercentEncoding(
                withAllowedCharacters: InvitationContinuation.inviterFragmentAllowedChars)
        {
            storedValue += inviterPayloadSeparator + encoded
        }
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
        let baseRaw: String
        let inviterName: String?
        if let range = raw.range(of: inviterPayloadSeparator) {
            baseRaw = String(raw[..<range.lowerBound])
            let encodedName = String(raw[range.upperBound...])
            inviterName = InvitationContinuation.sanitizeInviterName(encodedName.removingPercentEncoding ?? encodedName)
        } else {
            baseRaw = raw
            inviterName = nil
        }
        if baseRaw.hasPrefix(groupPayloadPrefix) {
            let token = String(baseRaw.dropFirst(groupPayloadPrefix.count))
            guard InvitationContinuation.isValidToken(token) else {
                try? FileManager.default.removeItem(at: url)
                deleteKeychain(id)
                throw ReadError.corruptOrMissing
            }
            return .init(id: id, token: token, kind: .group, inviterName: inviterName)
        }
        guard InvitationContinuation.isValidToken(baseRaw) else {
            try? FileManager.default.removeItem(at: url)
            deleteKeychain(id)
            throw ReadError.corruptOrMissing
        }
        return .init(id: id, token: baseRaw, kind: .friend, inviterName: inviterName)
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
