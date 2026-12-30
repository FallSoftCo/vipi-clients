import CryptoKit
import Foundation
import Security
import VipiCore

/// Injectable key provider so unit tests exercise real AES-GCM encryption without Keychain state.
protocol MyPhoneAiKeyProvider: Sendable {
    func loadKey() -> SymmetricKey?
    func loadOrCreateKey() -> SymmetricKey?
    func deleteKey()
}

/// Hardware-backed Keychain symmetric key provider scoped exclusively to this device.
struct KeychainMyPhoneAiKeyProvider: MyPhoneAiKeyProvider {
    static let service = "co.fallsoft.vipi"
    static let account = "co.fallsoft.vipi.my_phone_ai"

    func loadKey() -> SymmetricKey? {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: Self.service,
            kSecAttrAccount as String: Self.account,
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne
        ]
        var item: CFTypeRef?
        guard SecItemCopyMatching(query as CFDictionary, &item) == errSecSuccess,
            let data = item as? Data,
            data.count == 32
        else {
            return nil
        }
        return SymmetricKey(data: data)
    }

    func loadOrCreateKey() -> SymmetricKey? {
        if let existing = loadKey() { return existing }
        let key = SymmetricKey(size: .bits256)
        let keyData = key.withUnsafeBytes { Data($0) }
        let attributes: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: Self.service,
            kSecAttrAccount as String: Self.account,
            kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly,
            kSecValueData as String: keyData
        ]
        let status = SecItemAdd(attributes as CFDictionary, nil)
        if status == errSecSuccess { return key }
        if status == errSecDuplicateItem { return loadKey() }
        return nil
    }

    func deleteKey() {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: Self.service,
            kSecAttrAccount as String: Self.account
        ]
        SecItemDelete(query as CFDictionary)
    }
}

/// Typed storage failure for encrypted local `"My Phone"` media blobs.
enum MyPhoneAiMediaStoreError: Error, Sendable, Equatable {
    case invalidRelativePath
    case keyUnavailable
    case payloadTooLarge
    case emptyPayload
    case decryptionFailed
}

/// Low-level AES-GCM file storage helpers enforcing strict basename validation,
/// `0o700`/`0o600` POSIX permissions, backup exclusion, and bounded reads.
enum MyPhoneAiEncryptedStorage {
    static let maxMediaBytes = 32 * 1_024 * 1_024

    static func readBoundedLocalFile(at url: URL) throws -> Data {
        let values = try url.resourceValues(forKeys: [.fileSizeKey])
        let size = values.fileSize ?? 0
        guard size > 0 else { throw MyPhoneAiMediaStoreError.emptyPayload }
        guard size <= maxMediaBytes else { throw MyPhoneAiMediaStoreError.payloadTooLarge }
        let data = try Data(contentsOf: url, options: .mappedIfSafe)
        guard !data.isEmpty else { throw MyPhoneAiMediaStoreError.emptyPayload }
        guard data.count <= maxMediaBytes else { throw MyPhoneAiMediaStoreError.payloadTooLarge }
        return data
    }

    static func canonicalDirectoryPath(_ url: URL) -> String {
        let resolved = url.resolvingSymlinksInPath().standardizedFileURL.path
        if resolved == "/private/var" || resolved.hasPrefix("/private/var/") {
            return String(resolved.dropFirst("/private".count))
        }
        if resolved == "/private/tmp" || resolved.hasPrefix("/private/tmp/") {
            return String(resolved.dropFirst("/private".count))
        }
        return resolved
    }

    static func writeEncryptedBlob(
        data: Data,
        relativePath: String,
        mediaDirectory: URL,
        keyProvider: any MyPhoneAiKeyProvider
    ) throws {
        guard MyPhoneAiPromptPolicy.isSafeAttachmentRelativePath(relativePath) else {
            throw MyPhoneAiMediaStoreError.invalidRelativePath
        }
        guard !data.isEmpty else { throw MyPhoneAiMediaStoreError.emptyPayload }
        guard data.count <= maxMediaBytes else { throw MyPhoneAiMediaStoreError.payloadTooLarge }
        guard let key = keyProvider.loadOrCreateKey() else {
            throw MyPhoneAiMediaStoreError.keyUnavailable
        }
        try ensureProtectedDirectory(mediaDirectory)
        let target = mediaDirectory.appendingPathComponent(relativePath, isDirectory: false)
        guard
            canonicalDirectoryPath(target.deletingLastPathComponent())
                == canonicalDirectoryPath(mediaDirectory)
        else {
            throw MyPhoneAiMediaStoreError.invalidRelativePath
        }
        let sealed = try AES.GCM.seal(data, using: key)
        guard let combined = sealed.combined else {
            throw MyPhoneAiMediaStoreError.decryptionFailed
        }
        try combined.write(
            to: target,
            options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]
        )
        hardenFileAttributes(target)
    }

    static func readEncryptedBlob(
        relativePath: String,
        mediaDirectory: URL,
        keyProvider: any MyPhoneAiKeyProvider
    ) throws -> Data {
        guard MyPhoneAiPromptPolicy.isSafeAttachmentRelativePath(relativePath) else {
            throw MyPhoneAiMediaStoreError.invalidRelativePath
        }
        let target = mediaDirectory.appendingPathComponent(relativePath, isDirectory: false)
        guard
            canonicalDirectoryPath(target.deletingLastPathComponent())
                == canonicalDirectoryPath(mediaDirectory)
        else {
            throw MyPhoneAiMediaStoreError.invalidRelativePath
        }
        guard let key = keyProvider.loadKey() else {
            throw MyPhoneAiMediaStoreError.keyUnavailable
        }
        let combined = try Data(contentsOf: target)
        guard let sealedBox = try? AES.GCM.SealedBox(combined: combined),
            let plaintext = try? AES.GCM.open(sealedBox, using: key)
        else {
            throw MyPhoneAiMediaStoreError.decryptionFailed
        }
        return plaintext
    }

    static func writeTempPlaybackFile(
        attachment: MyPhoneAiAttachment,
        mediaDirectory: URL,
        tempDirectory: URL,
        keyProvider: any MyPhoneAiKeyProvider
    ) throws -> URL {
        let data = try readEncryptedBlob(
            relativePath: attachment.relativePath,
            mediaDirectory: mediaDirectory,
            keyProvider: keyProvider
        )
        try ensureProtectedDirectory(tempDirectory)
        let ext = URL(fileURLWithPath: attachment.relativePath).pathExtension
        let safeExt = ext.isEmpty ? fileExtension(forMimeType: attachment.mimeType, fallback: "bin") : ext
        let tempURL =
            tempDirectory
            .appendingPathComponent("play-\(UUID().uuidString.lowercased()).\(safeExt)", isDirectory: false)
        try data.write(
            to: tempURL,
            options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]
        )
        hardenFileAttributes(tempURL)
        return tempURL
    }

    static func ensureProtectedDirectory(_ url: URL) throws {
        let fm = FileManager.default
        try fm.createDirectory(
            at: url,
            withIntermediateDirectories: true,
            attributes: [
                .posixPermissions: 0o700,
                .protectionKey: FileProtectionType.completeUntilFirstUserAuthentication
            ]
        )
        var mutableURL = url
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try? mutableURL.setResourceValues(values)
    }

    static func hardenFileAttributes(_ url: URL) {
        try? FileManager.default.setAttributes(
            [
                .posixPermissions: 0o600,
                .protectionKey: FileProtectionType.completeUntilFirstUserAuthentication
            ],
            ofItemAtPath: url.path
        )
        var mutableURL = url
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try? mutableURL.setResourceValues(values)
    }

    static func removeDirectoryIfExists(_ url: URL) {
        if FileManager.default.fileExists(atPath: url.path) {
            try? FileManager.default.removeItem(at: url)
        }
    }

    static func fileExtension(forMimeType mimeType: String, fallback: String) -> String {
        switch mimeType.lowercased() {
        case "image/png": return "png"
        case "image/heic": return "heic"
        case "image/jpeg", "image/jpg": return "jpg"
        case "audio/mp4", "audio/m4a": return "m4a"
        case "video/quicktime": return "mov"
        case "video/mp4": return "mp4"
        default: return fallback
        }
    }

    static func videoExtension(from url: URL) -> String {
        url.pathExtension.lowercased() == "mov" ? "mov" : "mp4"
    }

    static func userNotice(for error: MyPhoneAiMediaStoreError) -> String {
        switch error {
        case .payloadTooLarge:
            return "Choose a file smaller than 32 MB."
        case .emptyPayload:
            return "That recording or file was empty."
        case .invalidRelativePath, .keyUnavailable, .decryptionFailed:
            return "Couldn't store that attachment securely on this phone."
        }
    }
}
