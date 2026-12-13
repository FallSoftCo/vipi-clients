import Foundation
import Security

enum KeychainError: Error, Equatable, Sendable {
    case interactionNotAllowed
    case unexpectedStatus(OSStatus)

    init(status: OSStatus) {
        if status == errSecInteractionNotAllowed {
            self = .interactionNotAllowed
        } else {
            self = .unexpectedStatus(status)
        }
    }

    var isInteractionNotAllowed: Bool {
        self == .interactionNotAllowed
    }
}

enum KeychainStore {
    #if VIPI_MEDIA_QUALIFICATION
    private static let service = (Bundle.main.bundleIdentifier ?? "co.fallsoft.vipi.mediaqa") + ".private"
    #else
    private static let service = "co.fallsoft.vipi.private"
    #endif
    static var isMediaQualification: Bool {
        #if VIPI_MEDIA_QUALIFICATION
        return ["co.fallsoft.vipi.mediaqa", "co.fallsoft.vipi.mediaqa.viewer"].contains(
            Bundle.main.bundleIdentifier ?? "")
        #else
        return false
        #endif
    }
    static func save(_ data: Data, account: String) throws {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: service,
            kSecAttrAccount as String: account
        ]
        let attributes: [String: Any] = [
            kSecValueData as String: data,
            kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        ]
        let status = SecItemUpdate(query as CFDictionary, attributes as CFDictionary)
        if status == errSecItemNotFound {
            var item = query
            item[kSecValueData as String] = data
            item[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
            let added = SecItemAdd(item as CFDictionary, nil)
            guard added == errSecSuccess else { throw KeychainError(status: added) }
        } else if status != errSecSuccess {
            throw KeychainError(status: status)
        }
    }
    static func read(account: String) throws -> Data? {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: service,
            kSecAttrAccount as String: account, kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne
        ]
        var result: CFTypeRef?
        let status = SecItemCopyMatching(query as CFDictionary, &result)
        if status == errSecItemNotFound { return nil }
        guard status == errSecSuccess else { throw KeychainError(status: status) }
        return result as? Data
    }
    static func delete(account: String) {
        SecItemDelete(
            [
                kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: service,
                kSecAttrAccount as String: account
            ] as CFDictionary)
    }
    static func deleteChecked(account: String) throws {
        let status = SecItemDelete(
            [
                kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: service,
                kSecAttrAccount as String: account
            ] as CFDictionary)
        guard status == errSecSuccess || status == errSecItemNotFound else {
            throw KeychainError(status: status)
        }
    }
}
