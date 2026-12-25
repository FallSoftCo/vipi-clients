import Foundation
import VipiCore
import XCTest

/// Verifies every canonical golden vector in `qa/protocol/share-target-vectors-v1.json`
/// (shared identically with Android `:core:test`).
final class ShareTargetVectorTests: XCTestCase {
    private static func loadVectors() throws -> [String: Any] {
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
            .appendingPathComponent("share-target-vectors-v1.json")
        let data = try Data(contentsOf: fixtureURL)
        return try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    private static func hexToData(_ hex: String) -> Data {
        var bytes: [UInt8] = []
        bytes.reserveCapacity(hex.count / 2)
        var idx = hex.startIndex
        while idx < hex.endIndex {
            let next = hex.index(idx, offsetBy: 2)
            bytes.append(UInt8(hex[idx..<next], radix: 16)!)
            idx = next
        }
        return Data(bytes)
    }

    func testConstantsMatchGoldenVectors() throws {
        let root = try Self.loadVectors()
        let c = try XCTUnwrap(root["constants"] as? [String: Any])
        XCTAssertEqual(ShareTargetPolicy.maxFileBytes, (c["max_file_bytes"] as? NSNumber)?.int64Value)
        XCTAssertEqual(ShareTargetPolicy.maxItems, (c["max_items"] as? NSNumber)?.intValue)
        XCTAssertEqual(
            ShareTargetPolicy.maxCustomSoundDurationMs,
            (c["max_custom_sound_duration_ms"] as? NSNumber)?.int64Value
        )
        XCTAssertEqual(
            ShareTargetPolicy.stagedShareTTLMillis,
            (c["staged_share_ttl_ms"] as? NSNumber)?.int64Value
        )
        XCTAssertEqual(
            ShareTargetPolicy.maxFilenameLength,
            (c["max_filename_length"] as? NSNumber)?.intValue
        )
        XCTAssertEqual(ShareTargetPolicy.shareAppGroupID, c["share_app_group_id"] as? String)
        XCTAssertEqual(ShareTargetPolicy.shareURLScheme, c["share_url_scheme"] as? String)
    }

    func testFilenameSanitizationMatchesAllGoldenVectors() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["filename_cases"] as? [[String: Any]])
        XCTAssertFalse(cases.isEmpty)
        for entry in cases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let input = try XCTUnwrap(entry["input"] as? String)
            let expected = try XCTUnwrap(entry["expected"] as? String)
            let actual = ShareTargetCore.sanitizeFilename(input)
            XCTAssertEqual(actual, expected, "filename case '\(name)'")
            XCTAssertLessThanOrEqual(actual.count, ShareTargetPolicy.maxFilenameLength)
            XCTAssertFalse(actual.contains(".."))
            XCTAssertFalse(actual.contains("/") || actual.contains("\\"))
        }
    }

    func testMagicByteValidationMatchesAllGoldenVectors() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["magic_byte_cases"] as? [[String: Any]])
        XCTAssertFalse(cases.isEmpty)
        for entry in cases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let filename = try XCTUnwrap(entry["filename"] as? String)
            let declaredMime = entry["declared_mime"] as? String
            let headerHex = try XCTUnwrap(entry["header_hex"] as? String)
            let expectedSniffed = entry["expected_sniffed_mime"] as? String
            let expectedEffective = try XCTUnwrap(entry["expected_effective_mime"] as? String)
            let expectedSpoofed = try XCTUnwrap(entry["expected_spoofed"] as? Bool)
            let expectedRejected = try XCTUnwrap(entry["expected_rejected"] as? Bool)

            let actual = ShareTargetCore.inspectMagicBytes(
                header: Self.hexToData(headerHex),
                declaredFilename: filename,
                declaredMime: declaredMime
            )
            XCTAssertEqual(actual.sniffedMime, expectedSniffed, "sniffed '\(name)'")
            XCTAssertEqual(actual.effectiveMime, expectedEffective, "effective '\(name)'")
            XCTAssertEqual(actual.spoofedExtension, expectedSpoofed, "spoofed '\(name)'")
            XCTAssertEqual(actual.rejected, expectedRejected, "rejected '\(name)'")
        }
    }

    func testClassifyTextOrURLMatchesAllGoldenVectors() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["classify_text_cases"] as? [[String: Any]])
        XCTAssertFalse(cases.isEmpty)
        for entry in cases {
            let input = try XCTUnwrap(entry["input"] as? String)
            let expected = try XCTUnwrap(entry["expected_kind"] as? String)
            XCTAssertEqual(ShareTargetCore.classifyTextOrURL(input).rawValue, expected, input)
        }
    }

    func testRoutingMatchesAllGoldenVectors() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["routing_cases"] as? [[String: Any]])
        XCTAssertFalse(cases.isEmpty)
        for entry in cases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let isSignedIn = try XCTUnwrap(entry["is_signed_in"] as? Bool)
            let isGuest = try XCTUnwrap(entry["is_guest"] as? Bool)
            let rawItems = try XCTUnwrap(entry["items"] as? [[String: Any]])
            let items: [ShareItemDescriptor] = try rawItems.map { raw in
                let kindRaw = try XCTUnwrap(raw["kind"] as? String)
                let kind = try XCTUnwrap(SharePayloadKind(rawValue: kindRaw))
                let size = try XCTUnwrap((raw["size_bytes"] as? NSNumber)?.int64Value)
                let dur = (raw["duration_ms"] as? NSNumber)?.int64Value
                return ShareItemDescriptor(kind: kind, sizeBytes: size, durationMs: dur)
            }
            let expectedPrimary = entry["expected_primary"] as? String
            let expectedAccepted = try XCTUnwrap((entry["expected_accepted"] as? NSNumber)?.intValue)
            let expectedTruncated = try XCTUnwrap((entry["expected_truncated"] as? NSNumber)?.intValue)
            let expectedGuestAllowed = try XCTUnwrap(entry["expected_guest_allowed"] as? Bool)
            let expectedReason = entry["expected_rejected_reason"] as? String

            let result = ShareTargetCore.routeShare(items: items, isGuest: isGuest, isSignedIn: isSignedIn)
            XCTAssertEqual(result.primaryDestination?.rawValue, expectedPrimary, "primary '\(name)'")
            XCTAssertEqual(result.acceptedItems.count, expectedAccepted, "accepted '\(name)'")
            XCTAssertEqual(result.truncatedCount, expectedTruncated, "truncated '\(name)'")
            XCTAssertEqual(result.guestAllowed, expectedGuestAllowed, "guestAllowed '\(name)'")
            XCTAssertEqual(result.rejectedReason, expectedReason, "rejectedReason '\(name)'")
        }
    }

    func testTTLSweepMatchesAllGoldenVectors() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["ttl_cases"] as? [[String: Any]])
        XCTAssertFalse(cases.isEmpty)
        for entry in cases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let createdAt = try XCTUnwrap((entry["created_at_ms"] as? NSNumber)?.int64Value)
            let nowMs = try XCTUnwrap((entry["now_ms"] as? NSNumber)?.int64Value)
            let expected = try XCTUnwrap(entry["expected_expired"] as? Bool)
            XCTAssertEqual(
                ShareTargetCore.isStagedShareExpired(createdAtMs: createdAt, nowMs: nowMs),
                expected,
                "ttl '\(name)'"
            )
        }
    }
}
