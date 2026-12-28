import Foundation
import XCTest

@testable import VipiCore

/// Cross-platform canonical golden vector test asserting `BroadcastE2eeCodec` and
/// `BroadcastSealedHeader` match `qa/protocol/broadcast-e2ee-v1.json` byte-for-byte.
final class BroadcastE2eeCodecTests: XCTestCase {
    private struct FixtureFile: Decodable {
        let schema_version: Int
        let valid_vectors: [ValidVector]
        let invalid_vectors: [InvalidVector]
    }

    private struct ValidVector: Decodable {
        let name: String
        let broadcast_id: String
        let key_b64: String
        let iv_b64: String
        let plaintext_utf8: String
        let ciphertext_b64: String
        let header_json: String
    }

    private struct InvalidVector: Decodable {
        let name: String
        let broadcast_id: String
        let key_b64: String
        let ciphertext_b64: String
    }

    private func loadFixture() throws -> FixtureFile {
        // Resolve qa/protocol/broadcast-e2ee-v1.json relative to this test file:
        // ios/VipiCore/Tests/VipiCoreTests/BroadcastE2eeCodecTests.swift -> repo root
        let fileURL = URL(fileURLWithPath: #filePath)
        let repoRoot =
            fileURL
            .deletingLastPathComponent()  // VipiCoreTests
            .deletingLastPathComponent()  // Tests
            .deletingLastPathComponent()  // VipiCore
            .deletingLastPathComponent()  // ios
            .deletingLastPathComponent()  // repo root
        let fixtureURL =
            repoRoot
            .appendingPathComponent("qa")
            .appendingPathComponent("protocol")
            .appendingPathComponent("broadcast-e2ee-v1.json")
        let data = try Data(contentsOf: fixtureURL)
        return try JSONDecoder().decode(FixtureFile.self, from: data)
    }

    func testCanonicalValidVectorsMatchEncryptDecryptAndHeaderByteForByte() throws {
        let fixture = try loadFixture()
        XCTAssertEqual(fixture.schema_version, 1)
        XCTAssertFalse(fixture.valid_vectors.isEmpty)

        for vector in fixture.valid_vectors {
            let key = try XCTUnwrap(Data(base64Encoded: vector.key_b64), "key for \(vector.name)")
            let iv = try XCTUnwrap(Data(base64Encoded: vector.iv_b64), "iv for \(vector.name)")

            // Deterministic encrypt MUST match fixture ciphertext byte-for-byte
            let encryptedB64 = BroadcastE2eeCodec.encryptToBase64(
                plaintextUtf8: vector.plaintext_utf8,
                broadcastId: vector.broadcast_id,
                key: key,
                nonce: iv
            )
            XCTAssertEqual(encryptedB64, vector.ciphertext_b64, "encrypt mismatch for \(vector.name)")

            // Decrypt MUST recover exact UTF-8 plaintext
            let decrypted = BroadcastE2eeCodec.decrypt(
                ciphertextBase64: vector.ciphertext_b64,
                broadcastId: vector.broadcast_id,
                key: key
            )
            XCTAssertEqual(decrypted, vector.plaintext_utf8, "decrypt mismatch for \(vector.name)")

            // Uppercase broadcastId MUST normalize to lowercase AAD seamlessly
            let decryptedUpper = BroadcastE2eeCodec.decrypt(
                ciphertextBase64: vector.ciphertext_b64,
                broadcastId: vector.broadcast_id.uppercased(),
                key: key
            )
            XCTAssertEqual(decryptedUpper, vector.plaintext_utf8, "uppercase AAD failed for \(vector.name)")

            // Sealed header decode + re-encode roundtrip
            let headerData = Data(vector.header_json.utf8)
            let decodedHeader = try XCTUnwrap(
                BroadcastSealedHeader.decodeJson(headerData),
                "header decode failed for \(vector.name)"
            )
            XCTAssertEqual(decodedHeader.version, 1)
            XCTAssertEqual(decodedHeader.broadcastId, vector.broadcast_id.lowercased())
            XCTAssertEqual(decodedHeader.keyB64, vector.key_b64)
            XCTAssertEqual(decodedHeader.keyData, key)

            let reencoded = decodedHeader.encodeJson()
            let redecoded = try XCTUnwrap(BroadcastSealedHeader.decodeJson(reencoded))
            XCTAssertEqual(redecoded, decodedHeader)
        }
    }

    func testCanonicalInvalidVectorsFailClosed() throws {
        let fixture = try loadFixture()
        XCTAssertFalse(fixture.invalid_vectors.isEmpty)

        for vector in fixture.invalid_vectors {
            let key = try XCTUnwrap(Data(base64Encoded: vector.key_b64), "key for \(vector.name)")
            let decrypted = BroadcastE2eeCodec.decrypt(
                ciphertextBase64: vector.ciphertext_b64,
                broadcastId: vector.broadcast_id,
                key: key
            )
            XCTAssertNil(decrypted, "invalid vector \(vector.name) MUST fail closed")
        }
    }

    func testMalformedShortKeyNonceAndHeaderFailClosed() {
        let bid = "4e289f2e-f894-4e4a-951e-14d41db54811"
        let validKey = BroadcastE2eeCodec.generateKey()
        XCTAssertEqual(validKey.count, 32)
        XCTAssertEqual(BroadcastE2eeCodec.generateNonce().count, 12)

        XCTAssertNil(
            BroadcastE2eeCodec.encrypt(
                plaintext: Data("hi".utf8),
                broadcastId: bid,
                key: Data(repeating: 1, count: 16)
            )
        )
        XCTAssertNil(
            BroadcastE2eeCodec.encrypt(
                plaintext: Data("hi".utf8),
                broadcastId: bid,
                key: validKey,
                nonce: Data(repeating: 2, count: 8)
            )
        )
        XCTAssertNil(
            BroadcastE2eeCodec.decrypt(
                ciphertext: Data([0x56, 0x42, 0x31, 0x00, 0x01]),
                broadcastId: bid,
                key: validKey
            )
        )

        // Wrong header version / wrong key length / non-UUID broadcast_id
        let badVersion =
            #"{"v":2,"broadcast_id":"4e289f2e-f894-4e4a-951e-14d41db54811","key_b64":"ABEiM0RVZneImaq7zN3u/wARIjNEVWZ3iJmqu8zd7v8="}"#
        XCTAssertNil(BroadcastSealedHeader.decodeJson(Data(badVersion.utf8)))
        let badUuid =
            #"{"v":1,"broadcast_id":"not-a-uuid","key_b64":"ABEiM0RVZneImaq7zN3u/wARIjNEVWZ3iJmqu8zd7v8="}"#
        XCTAssertNil(BroadcastSealedHeader.decodeJson(Data(badUuid.utf8)))
        let badKey =
            #"{"v":1,"broadcast_id":"4e289f2e-f894-4e4a-951e-14d41db54811","key_b64":"AAAA"}"#
        XCTAssertNil(BroadcastSealedHeader.decodeJson(Data(badKey.utf8)))
    }

    func testRandomEncryptRoundtripAndWrongKeyRejected() {
        let bid = UUID().uuidString.lowercased()
        let key = BroadcastE2eeCodec.generateKey()
        let otherKey = BroadcastE2eeCodec.generateKey()
        let plaintext = #"{"broadcast_id":"\#(bid)","kind":"status_note","text":"Hello 🌍"}"#
        let ct = BroadcastE2eeCodec.encryptToBase64(plaintextUtf8: plaintext, broadcastId: bid, key: key)
        XCTAssertNotNil(ct)
        XCTAssertEqual(BroadcastE2eeCodec.decrypt(ciphertextBase64: ct!, broadcastId: bid, key: key), plaintext)
        XCTAssertNil(BroadcastE2eeCodec.decrypt(ciphertextBase64: ct!, broadcastId: bid, key: otherKey))
    }
}
