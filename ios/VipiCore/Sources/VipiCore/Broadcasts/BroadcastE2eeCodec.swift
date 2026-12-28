import CryptoKit
import Foundation

/// Per-recipient sealed header payload wrapped inside Signal `SealedSender` (`cipher_type = 4`).
/// Matches `qa/protocol/broadcast-e2ee-v1.json` byte-for-byte.
public struct BroadcastSealedHeader: Equatable, Hashable, Sendable {
    public static let schemaVersion = 1
    public static let maxSenderNameGraphemes = 64

    public let version: Int
    public let broadcastId: String
    public let keyB64: String
    public let senderName: String?

    public init(
        version: Int = BroadcastSealedHeader.schemaVersion,
        broadcastId: String,
        keyB64: String,
        senderName: String? = nil
    ) {
        self.version = version
        self.broadcastId = broadcastId.lowercased()
        self.keyB64 = keyB64
        if let senderName {
            let clean = BroadcastGraphemes.truncate(
                BroadcastGraphemes.sanitizeSingleLine(senderName),
                maxGraphemes: Self.maxSenderNameGraphemes
            )
            self.senderName = clean.isEmpty ? nil : clean
        } else {
            self.senderName = nil
        }
    }

    public var keyData: Data? {
        guard let decoded = BroadcastsPolicy.decodeStrictBase64(keyB64),
            decoded.count == BroadcastE2eeCodec.keyByteCount
        else {
            return nil
        }
        return decoded
    }

    public func encodeJson() -> Data {
        var fields: [String: BroadcastJson] = [
            "v": .intVal(Int64(version)),
            "broadcast_id": .strVal(broadcastId.lowercased()),
            "key_b64": .strVal(keyB64)
        ]
        if let senderName, !senderName.isEmpty {
            fields["sender_name"] = .strVal(senderName)
        }
        return Data(BroadcastJson.objVal(fields).toCanonicalJson().utf8)
    }

    public static func decodeJson(_ data: Data) -> BroadcastSealedHeader? {
        guard let raw = String(data: data, encoding: .utf8),
            case .objVal(let entries) = BroadcastJson.parse(raw),
            let version = entries["v"]?.strictInt(),
            version == schemaVersion,
            let rawBid = entries["broadcast_id"]?.strictString(),
            let cleanBid = BroadcastsPolicy.canonicalUuid(rawBid),
            let keyB64 = entries["key_b64"]?.strictString(),
            let keyBytes = BroadcastsPolicy.decodeStrictBase64(keyB64),
            keyBytes.count == BroadcastE2eeCodec.keyByteCount
        else {
            return nil
        }
        let senderName: String?
        if let rawSender = entries["sender_name"] {
            if rawSender == .null {
                senderName = nil
            } else if let str = rawSender.strictString() {
                let clean = BroadcastGraphemes.truncate(
                    BroadcastGraphemes.sanitizeSingleLine(str),
                    maxGraphemes: maxSenderNameGraphemes
                )
                senderName = clean.isEmpty ? nil : clean
            } else {
                return nil
            }
        } else {
            senderName = nil
        }
        return BroadcastSealedHeader(
            version: version,
            broadcastId: cleanBid,
            keyB64: keyB64,
            senderName: senderName
        )
    }
}

/// Cross-platform Floor `+1` Broadcast E2EE content codec (`VB1\0` + AES-256-GCM).
///
/// Wire format (asserted byte-for-byte against `qa/protocol/broadcast-e2ee-v1.json`):
/// `Base64( "VB1\0" || iv_12B || AES256GCM(key_32B, iv_12B, plaintext_utf8, aad) )`
/// where `aad = UTF8("vipi-broadcast-v1:" + broadcastId.lowercased())`.
public enum BroadcastE2eeCodec: Sendable {
    public static let magic = Data([0x56, 0x42, 0x31, 0x00])  // "VB1\0"
    public static let keyByteCount = 32
    public static let nonceByteCount = 12
    public static let tagByteCount = 16
    public static let minWireByteCount = magic.count + nonceByteCount + tagByteCount
    public static let aadPrefix = "vipi-broadcast-v1:"

    public static func generateKey() -> Data {
        let key = SymmetricKey(size: .bits256)
        return key.withUnsafeBytes { Data($0) }
    }

    public static func generateNonce() -> Data {
        Data(AES.GCM.Nonce())
    }

    public static func aad(for broadcastId: String) -> Data {
        Data((aadPrefix + broadcastId.lowercased()).utf8)
    }

    public static func encrypt(
        plaintext: Data,
        broadcastId: String,
        key: Data,
        nonce: Data? = nil
    ) -> Data? {
        guard !broadcastId.isEmpty, key.count == keyByteCount else { return nil }
        let gcmNonce: AES.GCM.Nonce
        if let nonce {
            guard nonce.count == nonceByteCount, let parsed = try? AES.GCM.Nonce(data: nonce) else {
                return nil
            }
            gcmNonce = parsed
        } else {
            gcmNonce = AES.GCM.Nonce()
        }
        let symmetricKey = SymmetricKey(data: key)
        guard
            let sealed = try? AES.GCM.seal(
                plaintext,
                using: symmetricKey,
                nonce: gcmNonce,
                authenticating: aad(for: broadcastId)
            )
        else {
            return nil
        }
        var out = Data()
        out.reserveCapacity(magic.count + nonceByteCount + sealed.ciphertext.count + sealed.tag.count)
        out.append(magic)
        out.append(contentsOf: gcmNonce)
        out.append(sealed.ciphertext)
        out.append(sealed.tag)
        return out
    }

    public static func encryptToBase64(
        plaintextUtf8: String,
        broadcastId: String,
        key: Data,
        nonce: Data? = nil
    ) -> String? {
        guard
            let wire = encrypt(
                plaintext: Data(plaintextUtf8.utf8),
                broadcastId: broadcastId,
                key: key,
                nonce: nonce
            )
        else {
            return nil
        }
        return BroadcastsPolicy.encodeBase64(wire)
    }

    public static func decrypt(
        ciphertext: Data,
        broadcastId: String,
        key: Data
    ) -> Data? {
        guard !broadcastId.isEmpty,
            key.count == keyByteCount,
            ciphertext.count >= minWireByteCount
        else {
            return nil
        }
        let start = ciphertext.startIndex
        let magicEnd = ciphertext.index(start, offsetBy: magic.count)
        guard ciphertext[start..<magicEnd] == magic else { return nil }
        let nonceEnd = ciphertext.index(magicEnd, offsetBy: nonceByteCount)
        let tagStart = ciphertext.index(ciphertext.endIndex, offsetBy: -tagByteCount)
        guard nonceEnd <= tagStart else { return nil }
        guard
            let gcmNonce = try? AES.GCM.Nonce(data: ciphertext[magicEnd..<nonceEnd]),
            let sealedBox = try? AES.GCM.SealedBox(
                nonce: gcmNonce,
                ciphertext: ciphertext[nonceEnd..<tagStart],
                tag: ciphertext[tagStart..<ciphertext.endIndex]
            ),
            let plaintext = try? AES.GCM.open(
                sealedBox,
                using: SymmetricKey(data: key),
                authenticating: aad(for: broadcastId)
            )
        else {
            return nil
        }
        return plaintext
    }

    public static func decrypt(
        ciphertextBase64: String,
        broadcastId: String,
        key: Data
    ) -> String? {
        guard let wire = BroadcastsPolicy.decodeStrictBase64(ciphertextBase64),
            let plaintext = decrypt(ciphertext: wire, broadcastId: broadcastId, key: key)
        else {
            return nil
        }
        return String(data: plaintext, encoding: .utf8)
    }
}
