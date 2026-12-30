import Foundation
import Security

/// Enabling previews grants the extension access to this account's encrypted vault.
/// The app-only sign-in and refresh credentials are never shared.
struct NotificationGrant: Codable, Equatable {
    let account: UUID
    let epoch: UUID
    let key: Data
}

struct NotificationConsent: Codable, Equatable {
    let epoch: UUID
    let since: Double
    init(now: Date = Date()) {
        epoch = UUID()
        since = now.timeIntervalSince1970
    }
}

enum NotificationAccess {
    enum GrantError: Error, Equatable {
        case keychainInteractionNotAllowed
        case keychainStatus(OSStatus)
    }

    static let group = "group.co.fallsoft.vipi.notifications"
    static let nseCommittedDarwinNotification = "co.fallsoft.vipi.nse.committed"
    static let voiceNoteCaptionsFileName = "voice-note-captions-enabled.json"
    private static let maxVoiceNoteCaptionsBytes = 256

    private struct VoiceNoteCaptionsSnapshot: Codable, Sendable {
        let enabled: Bool
    }

    static func isVoiceNoteCaptionsAllowed(root: URL? = NotificationAccess.root) -> Bool {
        guard let root else { return true }
        let fileURL = root.appendingPathComponent(voiceNoteCaptionsFileName, isDirectory: false)
        guard
            let values = try? fileURL.resourceValues(forKeys: [.isSymbolicLinkKey, .isRegularFileKey, .fileSizeKey]),
            values.isSymbolicLink != true,
            values.isRegularFile == true,
            let fileSize = values.fileSize,
            fileSize > 0,
            fileSize <= maxVoiceNoteCaptionsBytes,
            let data = try? Data(contentsOf: fileURL),
            data.count <= maxVoiceNoteCaptionsBytes,
            let snapshot = try? JSONDecoder().decode(VoiceNoteCaptionsSnapshot.self, from: data)
        else { return true }
        return snapshot.enabled
    }

    static func setVoiceNoteCaptionsAllowed(_ enabled: Bool, root: URL? = NotificationAccess.root) {
        guard let root else { return }
        let fm = FileManager.default
        try? fm.createDirectory(
            at: root,
            withIntermediateDirectories: true,
            attributes: [.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication]
        )
        let fileURL = root.appendingPathComponent(voiceNoteCaptionsFileName, isDirectory: false)
        guard let data = try? JSONEncoder().encode(VoiceNoteCaptionsSnapshot(enabled: enabled)) else { return }
        try? data.write(to: fileURL, options: .atomic)
        try? fm.setAttributes(
            [.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication],
            ofItemAtPath: fileURL.path
        )
    }

    static func clearVoiceNoteCaptionsPreference(root: URL? = NotificationAccess.root) {
        guard let root else { return }
        let fileURL = root.appendingPathComponent(voiceNoteCaptionsFileName, isDirectory: false)
        if FileManager.default.fileExists(atPath: fileURL.path) {
            try? FileManager.default.removeItem(at: fileURL)
        }
    }

    static func postNSECommittedNotification() {
        let center = CFNotificationCenterGetDarwinNotifyCenter()
        CFNotificationCenterPostNotification(
            center,
            CFNotificationName(nseCommittedDarwinNotification as CFString),
            nil,
            nil,
            true
        )
    }

    #if !VIPI_NOTIFICATION_EXTENSION
    static let nseCommittedNotificationName = Notification.Name("co.fallsoft.vipi.nse.committed.local")

    private final class DarwinBridgeToken: NSObject {}
    private static let darwinBridgeLock = NSLock()
    private nonisolated(unsafe) static var darwinBridgeToken: DarwinBridgeToken?

    static func ensureNSECommitObserverRegistered() {
        darwinBridgeLock.lock()
        defer { darwinBridgeLock.unlock() }
        guard darwinBridgeToken == nil else { return }
        let token = DarwinBridgeToken()
        darwinBridgeToken = token
        let center = CFNotificationCenterGetDarwinNotifyCenter()
        CFNotificationCenterAddObserver(
            center,
            Unmanaged.passUnretained(token).toOpaque(),
            { _, _, _, _, _ in
                NotificationCenter.default.post(
                    name: NotificationAccess.nseCommittedNotificationName,
                    object: nil
                )
            },
            nseCommittedDarwinNotification as CFString,
            nil,
            .deliverImmediately
        )
    }
    #endif

    static var root: URL? {
        FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: group)?.appendingPathComponent(
            "Messages", isDirectory: true)
    }
    static var legacyRoot: URL {
        FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent(
            "Messages", isDirectory: true)
    }
    private static func query() throws -> [String: Any] {
        guard let group = Bundle.main.object(forInfoDictionaryKey: "VipiNotificationKeyGroup") as? String,
            !group.isEmpty, !group.contains("$")
        else { throw MessageVault.Failure.missingKey }
        return [
            kSecClass as String: kSecClassGenericPassword, kSecAttrAccessGroup as String: group,
            kSecAttrService as String: "co.fallsoft.vipi.notification-preview", kSecAttrAccount as String: "active"
        ]
    }
    static func grant() throws -> NotificationGrant? {
        var query = try query()
        query[kSecReturnData as String] = true
        var result: CFTypeRef?
        let status = SecItemCopyMatching(query as CFDictionary, &result)
        if status == errSecItemNotFound { return nil }
        if status == errSecInteractionNotAllowed { throw GrantError.keychainInteractionNotAllowed }
        guard status == errSecSuccess else { throw GrantError.keychainStatus(status) }
        guard let data = result as? Data else { throw MessageVault.Failure.missingKey }
        return try JSONDecoder().decode(NotificationGrant.self, from: data)
    }
    static func revoke() throws {
        let status = SecItemDelete(try query() as CFDictionary)
        guard status == errSecSuccess || status == errSecItemNotFound else { throw MessageVault.Failure.missingKey }
    }
    static func applyBackgroundSafeProtection(to folder: URL, databaseURL: URL) {
        let fm = FileManager.default
        let attrs: [FileAttributeKey: Any] = [.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication]
        try? fm.setAttributes(attrs, ofItemAtPath: folder.path)
        let dbPaths = [databaseURL.path, databaseURL.path + "-wal", databaseURL.path + "-shm"]
        for path in dbPaths where fm.fileExists(atPath: path) {
            try? fm.setAttributes(attrs, ofItemAtPath: path)
        }
    }

    #if !VIPI_NOTIFICATION_EXTENSION
    static func authorize(_ grant: NotificationGrant) throws {
        let data = try JSONEncoder().encode(grant)
        var query = try query()
        let status = SecItemUpdate(
            query as CFDictionary,
            [
                kSecValueData as String: data,
                kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
            ] as CFDictionary)
        if status == errSecSuccess { return }
        guard status == errSecItemNotFound else { throw MessageVault.Failure.missingKey }
        query[kSecValueData as String] = data
        query[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        guard SecItemAdd(query as CFDictionary, nil) == errSecSuccess else { throw MessageVault.Failure.missingKey }
    }
    static func storageRoot(for account: UUID, shared: URL? = root, legacy: URL = legacyRoot) throws -> URL {
        let marker = "notification-store-location-" + account.uuidString.lowercased()
        let migrated = try KeychainStore.read(account: marker) != nil
        guard let root = shared else {
            guard !migrated else { throw MessageVault.Failure.incompatible }
            return legacy
        }
        let fm = FileManager.default
        try fm.createDirectory(
            at: root, withIntermediateDirectories: true,
            attributes: [.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication])
        try? fm.setAttributes(
            [.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication],
            ofItemAtPath: root.path)
        let name = account.uuidString.lowercased()
        let old = legacy.appendingPathComponent(name)
        let destination = root.appendingPathComponent(name)
        if !migrated {
            // Pin the destination before rename. A crash can leave either original
            // folder, and the next open resumes the same move without creating a second DB.
            try KeychainStore.save(Data([1]), account: marker)
        }
        if fm.fileExists(atPath: old.path) {
            // Migrate only before opening any connection. Rename the entire folder including WAL
            // and SHM atomically. Never copy a live DB, merge directories or overwrite a newer store.
            guard renamex_np(old.path, destination.path, UInt32(RENAME_EXCL)) == 0 else {
                throw POSIXError(POSIXErrorCode(rawValue: errno) ?? .EIO)
            }
        }
        return root
    }
    #endif
    static func line(_ text: String, limit: Int = 160, preserveIsolates: Bool = false) -> String {
        let bidiControls =
            preserveIsolates
            ? "\u{061c}\u{200e}\u{200f}\u{202a}\u{202b}\u{202c}\u{202d}\u{202e}\u{2066}\u{2067}"
            : "\u{061c}\u{200e}\u{200f}\u{202a}\u{202b}\u{202c}\u{202d}\u{202e}\u{2066}\u{2067}\u{2068}\u{2069}"
        var breaks = CharacterSet.controlCharacters.union(.whitespacesAndNewlines)
        if preserveIsolates {
            breaks.subtract(CharacterSet(charactersIn: "\u{2068}\u{2069}"))
        }
        breaks.formUnion(CharacterSet(charactersIn: bidiControls))
        let line = text.components(separatedBy: breaks).filter { !$0.isEmpty }.joined(separator: " ")
        return line.count > limit ? String(line.prefix(limit - 1)) + "…" : line
    }
}
