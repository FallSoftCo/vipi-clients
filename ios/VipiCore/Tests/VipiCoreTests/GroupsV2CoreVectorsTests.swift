import Foundation
import VipiCore
import XCTest

/// Verifies every canonical vector in `qa/protocol/groups-v2-vectors-v1.json` (shared with Android
/// `:core:test`) against the pure Swift `VipiCore` Groups v2 protocol engine.
final class GroupsV2CoreVectorsTests: XCTestCase {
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
            .appendingPathComponent("groups-v2-vectors-v1.json")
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

    private static func parseMembers(_ raw: [[String: Any]]) throws -> [GroupsV2Member] {
        try raw.map { entry in
            let uid = try XCTUnwrap(entry["user_id"] as? String)
            let roleWire = try XCTUnwrap(entry["role"] as? String)
            let role = try XCTUnwrap(GroupsV2Role.fromWire(roleWire))
            return GroupsV2Member(userID: uid, role: role)
        }
    }

    private static func parseRoster(_ obj: [String: Any]) throws -> GroupsV2Roster {
        GroupsV2Roster(
            groupID: try XCTUnwrap(obj["group_id"] as? String),
            epoch: try XCTUnwrap((obj["epoch"] as? NSNumber)?.intValue),
            revision: try XCTUnwrap((obj["revision"] as? NSNumber)?.intValue),
            members: try parseMembers(try XCTUnwrap(obj["members"] as? [[String: Any]])),
            maxMembers: try XCTUnwrap((obj["max_members"] as? NSNumber)?.intValue)
        )
    }

    func testCanonicalConstantsMatchGoldenVectorSpec() throws {
        let root = try Self.loadVectors()
        let c = try XCTUnwrap(root["constants"] as? [String: Any])
        XCTAssertEqual(GroupsV2Policy.maxGroupMembersDefault, (c["max_group_members_default"] as? NSNumber)?.intValue)
        XCTAssertEqual(GroupsV2Policy.maxGroupMembersHardCap, (c["max_group_members_hard_cap"] as? NSNumber)?.intValue)
        XCTAssertEqual(GroupsV2Policy.largeGroupUxThreshold, (c["large_group_ux_threshold"] as? NSNumber)?.intValue)
        XCTAssertEqual(GroupsV2Policy.maxMentionsPerMessage, (c["max_mentions_per_message"] as? NSNumber)?.intValue)
        XCTAssertEqual(
            GroupsV2Policy.maxTabSplitParticipants,
            (c["max_tab_split_participants"] as? NSNumber)?.intValue
        )
        XCTAssertEqual(GroupsV2Policy.maxPollOrRsvpActors, (c["max_poll_or_rsvp_actors"] as? NSNumber)?.intValue)
        XCTAssertEqual(SenderKeyRotationPolicy.maxKeyAgeMs, (c["sender_key_max_age_ms"] as? NSNumber)?.int64Value)
        XCTAssertEqual(
            SenderKeyRotationPolicy.maxMessagesPerKey,
            (c["sender_key_max_messages"] as? NSNumber)?.intValue
        )
        XCTAssertEqual(GroupProtocolNegotiation.protocolV1, (c["protocol_v1"] as? NSNumber)?.intValue)
        XCTAssertEqual(GroupProtocolNegotiation.protocolV2, (c["protocol_v2"] as? NSNumber)?.intValue)
    }

    func testRosterHashVectorsMatchByteForByteUpTo250Members() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["roster_hash_vectors"] as? [[String: Any]])
        XCTAssertEqual(cases.count, 3)
        for entry in cases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let gid = try XCTUnwrap(entry["group_id"] as? String)
            let epoch = try XCTUnwrap((entry["epoch"] as? NSNumber)?.intValue)
            let revision = try XCTUnwrap((entry["revision"] as? NSNumber)?.intValue)
            let members = try Self.parseMembers(try XCTUnwrap(entry["members"] as? [[String: Any]]))

            XCTAssertEqual(
                GroupsV2RosterHash.compute(groupID: gid, epoch: epoch, revision: revision, members: members),
                entry["expected_hash_b64"] as? String,
                "hash b64 case=\(name)"
            )
            XCTAssertEqual(
                GroupsV2RosterHash.computeHex(groupID: gid, epoch: epoch, revision: revision, members: members),
                entry["expected_hash_hex"] as? String,
                "hash hex case=\(name)"
            )
            XCTAssertEqual(
                GroupsV2RosterHash.compute(
                    groupID: gid,
                    epoch: epoch,
                    revision: revision,
                    members: members.reversed()
                ),
                entry["expected_hash_b64"] as? String,
                "reversed order case=\(name)"
            )
        }
    }

    func testValidCompactControlTransitionsVerifyAndProduceExactNextRoster() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["compact_control_valid_vectors"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(cases.count, 8)
        for entry in cases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let currentRoster = try Self.parseRoster(try XCTUnwrap(entry["current_roster"] as? [String: Any]))
            let sender = try XCTUnwrap(entry["authenticated_sender"] as? String)
            let control = try CompactGroupControl.fromJSON(try XCTUnwrap(entry["control"] as? [String: Any]))

            let next = try GroupsV2ControlValidator.applyCompactControl(
                currentRoster: currentRoster,
                control: control,
                authenticatedSender: sender
            )
            XCTAssertEqual(next.epoch, (entry["expected_next_epoch"] as? NSNumber)?.intValue, name)
            XCTAssertEqual(next.revision, (entry["expected_next_revision"] as? NSNumber)?.intValue, name)
            XCTAssertEqual(next.members.count, (entry["expected_member_count"] as? NSNumber)?.intValue, name)
            XCTAssertEqual(GroupsV2RosterHash.compute(roster: next), entry["expected_next_hash_b64"] as? String, name)
            let expectedMembers = try Self.parseMembers(try XCTUnwrap(entry["expected_members"] as? [[String: Any]]))
            XCTAssertEqual(next.members, expectedMembers, name)

            // Canonical JSON round-trip check
            let reparsedDict = try XCTUnwrap(
                JSONSerialization.jsonObject(with: Data(control.toCanonicalJSON().utf8)) as? [String: Any]
            )
            XCTAssertEqual(try CompactGroupControl.fromJSON(reparsedDict), control, "roundtrip \(name)")
        }
    }

    func testInvalidCompactControlsFailClosedWithExactErrors() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["compact_control_invalid_vectors"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(cases.count, 10)
        for entry in cases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let expectedError = try XCTUnwrap(entry["expected_error"] as? String)
            let currentRoster = try Self.parseRoster(try XCTUnwrap(entry["current_roster"] as? [String: Any]))
            let sender = try XCTUnwrap(entry["authenticated_sender"] as? String)
            let control = try CompactGroupControl.fromJSON(try XCTUnwrap(entry["control"] as? [String: Any]))

            do {
                _ = try GroupsV2ControlValidator.applyCompactControl(
                    currentRoster: currentRoster,
                    control: control,
                    authenticatedSender: sender
                )
                XCTFail("Expected GroupsV2ValidationError(\(expectedError)) for \(name)")
            } catch let error as GroupsV2ValidationError {
                XCTAssertEqual(error.wireCode, expectedError, "Error code mismatch for \(name)")
            }
        }
    }

    func testBootstrapRosterPacketDecodeVerifyAndRoundTripMatchVectors() throws {
        let root = try Self.loadVectors()
        let section = try XCTUnwrap(root["bootstrap_roster_packet_vectors"] as? [String: Any])
        let valid = try XCTUnwrap(section["valid_packets"] as? [[String: Any]])
        XCTAssertEqual(valid.count, 2)

        for entry in valid {
            let name = try XCTUnwrap(entry["name"] as? String)
            let zlibData = Self.hexToData(try XCTUnwrap(entry["zlib_hex"] as? String))
            let fromZlib = try BootstrapRosterPacket.decodeAndVerify(zlibData)
            XCTAssertEqual(fromZlib.groupID, entry["expected_group_id"] as? String, name)
            XCTAssertEqual(fromZlib.epoch, (entry["expected_epoch"] as? NSNumber)?.intValue, name)
            XCTAssertEqual(fromZlib.revision, (entry["expected_revision"] as? NSNumber)?.intValue, name)
            XCTAssertEqual(fromZlib.keyGeneration, (entry["expected_key_generation"] as? NSNumber)?.intValue, name)
            XCTAssertEqual(fromZlib.members.count, (entry["expected_member_count"] as? NSNumber)?.intValue, name)
            XCTAssertEqual(fromZlib.rosterHash, entry["expected_roster_hash"] as? String, name)
            XCTAssertEqual(fromZlib.titleKeyB64, entry["expected_title_key_b64"] as? String, name)

            if let rawJSON = entry["raw_json"] as? String {
                let fromRaw = try BootstrapRosterPacket.decodeAndVerify(Data(rawJSON.utf8))
                XCTAssertEqual(fromRaw, fromZlib, name)
                XCTAssertEqual(String(data: fromRaw.encodeRaw(), encoding: .utf8), rawJSON, name)
            }

            let roundTripped = try BootstrapRosterPacket.decodeAndVerify(try fromZlib.encodeZlib())
            XCTAssertEqual(roundTripped, fromZlib, "zlib roundtrip \(name)")
        }

        let invalid = try XCTUnwrap(section["invalid_packets"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(invalid.count, 3)
        for entry in invalid {
            let name = try XCTUnwrap(entry["name"] as? String)
            let expectedError = try XCTUnwrap(entry["expected_error"] as? String)
            let payload = Self.hexToData(try XCTUnwrap(entry["payload_hex"] as? String))
            do {
                _ = try BootstrapRosterPacket.decodeAndVerify(payload)
                XCTFail("Expected BootstrapRosterPacket error(\(expectedError)) for \(name)")
            } catch let error as GroupsV2ValidationError {
                XCTAssertEqual(error.wireCode, expectedError, "Bootstrap error mismatch for \(name)")
            }
        }
    }

    func testPolicyThresholdsSenderKeyRotationAndProtocolNegotiationMatchVectors() throws {
        let root = try Self.loadVectors()
        let policyCases = try XCTUnwrap(root["policy_threshold_vectors"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(policyCases.count, 8)
        for entry in policyCases {
            let count = try XCTUnwrap((entry["member_count"] as? NSNumber)?.intValue)
            let b = GroupsV2Policy.behavior(for: count)
            XCTAssertEqual(b.isLargeGroup, entry["is_large_group"] as? Bool, "count=\(count)")
            XCTAssertEqual(
                b.perMemberReadReceiptsEnabled,
                entry["per_member_read_receipts_enabled"] as? Bool,
                "count=\(count)"
            )
            XCTAssertEqual(
                b.perMemberDeliveryReceiptsEnabled,
                entry["per_member_delivery_receipts_enabled"] as? Bool,
                "count=\(count)"
            )
            XCTAssertEqual(b.typingIndicatorsEnabled, entry["typing_indicators_enabled"] as? Bool, "count=\(count)")
            XCTAssertEqual(b.defaultPushLevel.rawValue, entry["default_push_level"] as? String, "count=\(count)")
            XCTAssertEqual(
                b.requireThumbnailFirstMedia,
                entry["require_thumbnail_first_media"] as? Bool,
                "count=\(count)"
            )
            XCTAssertEqual(
                b.maxMentionsPerMessage,
                (entry["max_mentions_per_message"] as? NSNumber)?.intValue,
                "count=\(count)"
            )
            XCTAssertEqual(
                b.maxTabSplitParticipants,
                (entry["max_tab_split_participants"] as? NSNumber)?.intValue,
                "count=\(count)"
            )
            XCTAssertEqual(
                b.maxPollOrRsvpActors,
                (entry["max_poll_or_rsvp_actors"] as? NSNumber)?.intValue,
                "count=\(count)"
            )
            XCTAssertEqual(
                b.continuousTtsAutoplayAllowed,
                entry["continuous_tts_autoplay_allowed"] as? Bool,
                "count=\(count)"
            )
            XCTAssertEqual(b.ringAllOnVoiceCall, entry["ring_all_on_voice_call"] as? Bool, "count=\(count)")
            XCTAssertEqual(b.broadcastPaymentProfile, entry["broadcast_payment_profile"] as? Bool, "count=\(count)")
        }

        XCTAssertTrue(GroupsV2Policy.isValidMemberLimit(250))
        XCTAssertTrue(GroupsV2Policy.isValidMemberLimit(500))
        XCTAssertFalse(GroupsV2Policy.isValidMemberLimit(1))
        XCTAssertFalse(GroupsV2Policy.isValidMemberLimit(501))
        XCTAssertTrue(GroupsV2Policy.isValidMentionCount(10))
        XCTAssertFalse(GroupsV2Policy.isValidMentionCount(11))
        XCTAssertTrue(GroupsV2Policy.isValidTabSplitParticipants(32))
        XCTAssertFalse(GroupsV2Policy.isValidTabSplitParticipants(33))
        XCTAssertTrue(GroupsV2Policy.isValidPollOrRsvpActors(500))
        XCTAssertFalse(GroupsV2Policy.isValidPollOrRsvpActors(501))
        XCTAssertEqual(GroupPushLevel(rawValue: "all"), .all)
        XCTAssertEqual(GroupPushLevel(rawValue: "mentions"), .mentions)
        XCTAssertEqual(GroupPushLevel(rawValue: "muted"), .muted)
        XCTAssertNil(GroupPushLevel(rawValue: "loud"))

        let rotCases = try XCTUnwrap(root["sender_key_rotation_vectors"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(rotCases.count, 6)
        for entry in rotCases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let stObj = try XCTUnwrap(entry["state"] as? [String: Any])
            let state = SenderKeyRotationState(
                keyGeneration: try XCTUnwrap((stObj["key_generation"] as? NSNumber)?.intValue),
                serverKeyGeneration: try XCTUnwrap((stObj["server_key_generation"] as? NSNumber)?.intValue),
                createdAtMs: try XCTUnwrap((stObj["created_at_ms"] as? NSNumber)?.int64Value),
                messagesSent: try XCTUnwrap((stObj["messages_sent"] as? NSNumber)?.intValue),
                memberRemovedSinceLastSend: try XCTUnwrap(stObj["member_removed_since_last_send"] as? Bool),
                deviceReplaced: try XCTUnwrap(stObj["device_replaced"] as? Bool)
            )
            let nowMs = try XCTUnwrap((entry["now_ms"] as? NSNumber)?.int64Value)
            let decision = SenderKeyRotationPolicy.evaluate(state: state, nowMs: nowMs)
            XCTAssertEqual(decision.mustRotate, entry["expected_must_rotate"] as? Bool, name)
            XCTAssertEqual(decision.reasons.map(\.rawValue), entry["expected_reasons"] as? [String], name)
        }

        let negCases = try XCTUnwrap(root["protocol_negotiation_vectors"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(negCases.count, 5)
        for entry in negCases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let currentVersion = try XCTUnwrap((entry["current_version"] as? NSNumber)?.intValue)
            let versions = try XCTUnwrap(entry["active_device_versions"] as? [NSNumber]).map(\.intValue)
            let dec = GroupProtocolNegotiation.evaluateUpgrade(
                currentVersion: currentVersion,
                activeMemberDeviceVersions: versions
            )
            XCTAssertEqual(dec.eligibleForUpgrade, entry["expected_eligible"] as? Bool, name)
            XCTAssertEqual(dec.targetVersion, (entry["expected_target_version"] as? NSNumber)?.intValue, name)
            XCTAssertEqual(dec.blockingDeviceCount, (entry["expected_blocking_count"] as? NSNumber)?.intValue, name)
        }
        XCTAssertTrue(GroupProtocolNegotiation.isValidTransition(from: 1, to: 2))
        XCTAssertTrue(GroupProtocolNegotiation.isValidTransition(from: 2, to: 2))
        XCTAssertFalse(GroupProtocolNegotiation.isValidTransition(from: 2, to: 1))
    }
}
