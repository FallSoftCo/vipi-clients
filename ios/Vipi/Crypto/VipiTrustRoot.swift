import Foundation
import LibSignalClient
import os

enum VipiTrustRoot {
    static let productionPublicKeyBase64 = "BT2UGs9mNAgJidHFqXjfnb1RBBumyZPC8mzDUGCVRdI3"
    #if DEBUG
    private static let testExtraPublicKeyLock = OSAllocatedUnfairLock<String?>(initialState: nil)
    static var testExtraPublicKeyBase64: String? {
        get { testExtraPublicKeyLock.withLock { $0 } }
        set { testExtraPublicKeyLock.withLock { $0 = newValue } }
    }
    #endif

    static let productionPublicKey: PublicKey = {
        guard let raw = Data(base64Encoded: productionPublicKeyBase64),
            let key = try? PublicKey(raw)
        else { fatalError("Invalid pinned trust root key") }
        return key
    }()

    static var defaultTrustRoots: [PublicKey] {
        #if DEBUG
        if let extra = testExtraPublicKeyBase64
            ?? ProcessInfo.processInfo.environment["VIPI_TEST_TRUST_ROOT_PUBLIC_KEY"],
            let raw = Data(base64Encoded: extra),
            let key = try? PublicKey(raw)
        {
            return [productionPublicKey, key]
        }
        #endif
        return [productionPublicKey]
    }
}

struct SealedReceiptPayload: Codable {
    let version: Int
    let kind: String
    let sender: String
    let recipient: String
    let sender_device_id: String?
    let receipt_type: String
    let message_ids: [String]
    let createdAt: Int64
}
