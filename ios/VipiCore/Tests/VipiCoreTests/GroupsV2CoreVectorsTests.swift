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
                GroupsV2RosterHash.compute(groupID: gid, revision: revision, members: members),
                entry["expected_hash_b64"] as? String,
                "hash b64 case=\(name)"
            )
            XCTAssertEqual(
                GroupsV2RosterHash.computeHex(groupID: gid, revision: revision, members: members),
                entry["expected_hash_hex"] as? String,
                "hash hex case=\(name)"
            )
            // Mutable server epoch MUST NOT alter canonical roster_hash.
            XCTAssertEqual(
                GroupsV2RosterHash.compute(groupID: gid, epoch: epoch, revision: revision, members: members),
                entry["expected_hash_b64"] as? String,
                "epoch-compat case=\(name)"
            )
            XCTAssertEqual(
                GroupsV2RosterHash.compute(groupID: gid, epoch: epoch + 99, revision: revision, members: members),
                entry["expected_hash_b64"] as? String,
                "epoch-bumped invariance case=\(name)"
            )
            XCTAssertEqual(
                GroupsV2RosterHash.compute(
                    roster: GroupsV2Roster(groupID: gid, epoch: epoch + 42, revision: revision, members: members)
                ),
                entry["expected_hash_b64"] as? String,
                "roster epoch invariance case=\(name)"
            )
            XCTAssertEqual(
                GroupsV2RosterHash.compute(
                    groupID: gid,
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
            let envelopeEpoch = (entry["envelope_epoch"] as? NSNumber)?.intValue

            let next = try GroupsV2ControlValidator.applyCompactControl(
                currentRoster: currentRoster,
                control: control,
                authenticatedSender: sender,
                envelopeEpoch: envelopeEpoch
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
            let envelopeEpoch = (entry["envelope_epoch"] as? NSNumber)?.intValue

            do {
                _ = try GroupsV2ControlValidator.applyCompactControl(
                    currentRoster: currentRoster,
                    control: control,
                    authenticatedSender: sender,
                    envelopeEpoch: envelopeEpoch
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

    func testSKDMPayloadVectorsMatchByteForByteAndRejectTampered() throws {
        let root = try Self.loadVectors()
        let section = try XCTUnwrap(root["skdm_payload_vectors"] as? [String: Any])
        XCTAssertEqual(GroupV2SKDMPayload.wireKind, section["wire_kind"] as? String)

        let valid = try XCTUnwrap(section["valid_payloads"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(valid.count, 3)
        for entry in valid {
            let name = try XCTUnwrap(entry["name"] as? String)
            let canonicalJSON = try XCTUnwrap(entry["canonical_json"] as? String)
            let inputJSON = (entry["input_json"] as? String) ?? canonicalJSON
            let exp = try XCTUnwrap(entry["expected"] as? [String: Any])

            let decoded = try GroupV2SKDMPayload.decode(Data(inputJSON.utf8))
            XCTAssertEqual(decoded.groupID, exp["group_id"] as? String, name)
            XCTAssertEqual(decoded.distributionID, exp["distribution_id"] as? String, name)
            XCTAssertEqual(decoded.senderID, exp["sender_id"] as? String, name)
            XCTAssertEqual(decoded.senderDeviceID, exp["sender_device_id"] as? String, name)
            XCTAssertEqual(decoded.keyGeneration, (exp["key_generation"] as? NSNumber)?.intValue, name)
            XCTAssertEqual(decoded.skdmB64, exp["skdm_b64"] as? String, name)
            XCTAssertEqual(decoded.bootstrapRosterZlib, exp["bootstrap_roster_zlib"] as? String, name)
            XCTAssertFalse(try decoded.skdmBytes().isEmpty, name)
            if let bsBytes = try decoded.bootstrapRosterZlibBytes() {
                let bsPacket = try BootstrapRosterPacket.decodeAndVerify(bsBytes)
                XCTAssertEqual(bsPacket.groupID, decoded.groupID, name)
            } else {
                XCTAssertNil(decoded.bootstrapRosterZlib, name)
            }

            XCTAssertEqual(try decoded.encodeJSON(), canonicalJSON, "canonical encode \(name)")
            XCTAssertEqual(try GroupV2SKDMPayload.decode(try decoded.encode()), decoded, "roundtrip \(name)")
        }

        let invalid = try XCTUnwrap(section["invalid_payloads"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(invalid.count, 10)
        for entry in invalid {
            let name = try XCTUnwrap(entry["name"] as? String)
            let expectedError = try XCTUnwrap(entry["expected_error"] as? String)
            let rawJSON = try XCTUnwrap(entry["raw_json"] as? String)
            do {
                _ = try GroupV2SKDMPayload.decode(Data(rawJSON.utf8))
                XCTFail("Expected GroupV2SKDMPayload error(\(expectedError)) for \(name)")
            } catch let error as GroupsV2ValidationError {
                XCTAssertEqual(error.wireCode, expectedError, "SKDM error mismatch for \(name)")
            }
        }

        // Encode-side strict validation.
        let upper = GroupV2SKDMPayload(
            groupID: "10000000-0000-4000-8000-000000000001".uppercased(),
            distributionID: "10000000-0000-4000-8000-000000000001",
            senderID: "AAAAAAAA-0000-4000-8000-000000000001",
            senderDeviceID: "A1A1A1A1-0000-4000-8000-000000000011",
            keyGeneration: 1,
            skdmB64: "AQIDBA=="
        )
        let decodedUpper = try GroupV2SKDMPayload.decode(try upper.encode())
        XCTAssertEqual(decodedUpper.groupID, "10000000-0000-4000-8000-000000000001")
        XCTAssertEqual(decodedUpper.senderID, "aaaaaaaa-0000-4000-8000-000000000001")

        let mismatched = GroupV2SKDMPayload(
            groupID: "10000000-0000-4000-8000-000000000001",
            distributionID: "20000000-0000-4000-8000-000000000002",
            senderID: "aaaaaaaa-0000-4000-8000-000000000001",
            senderDeviceID: "a1a1a1a1-0000-4000-8000-000000000011",
            keyGeneration: 1,
            skdmB64: "AQIDBA=="
        )
        XCTAssertThrowsError(try mismatched.encode()) { error in
            XCTAssertEqual(error as? GroupsV2ValidationError, .distributionIDMismatch)
        }
    }

    func testBroadcastPayloadVectorsMatchByteForByteAndRejectTampered() throws {
        let root = try Self.loadVectors()
        let section = try XCTUnwrap(root["broadcast_payload_vectors"] as? [String: Any])
        XCTAssertEqual(GroupV2BroadcastPayload.wireKind, section["wire_kind"] as? String)

        let valid = try XCTUnwrap(section["valid_payloads"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(valid.count, 5)
        for entry in valid {
            let name = try XCTUnwrap(entry["name"] as? String)
            let canonicalJSON = try XCTUnwrap(entry["canonical_json"] as? String)
            let exp = try XCTUnwrap(entry["expected"] as? [String: Any])

            let decoded = try GroupV2BroadcastPayload.decode(Data(canonicalJSON.utf8))
            XCTAssertEqual(decoded.messageID, exp["message_id"] as? String, name)
            XCTAssertEqual(decoded.groupID, exp["group_id"] as? String, name)
            XCTAssertEqual(decoded.senderID, exp["sender_id"] as? String, name)
            XCTAssertEqual(decoded.senderDeviceID, exp["sender_device_id"] as? String, name)
            XCTAssertEqual(decoded.epoch, (exp["epoch"] as? NSNumber)?.intValue, name)
            XCTAssertEqual(decoded.membershipRevision, (exp["membership_revision"] as? NSNumber)?.intValue, name)
            XCTAssertEqual(decoded.createdAtMs, (exp["created_at_ms"] as? NSNumber)?.int64Value, name)
            XCTAssertEqual(decoded.text, exp["text"] as? String, name)
            XCTAssertEqual(decoded.attachmentJSON, exp["attachment_json"] as? String, name)
            XCTAssertEqual(decoded.chatFeaturesJSON, exp["chat_features_json"] as? String, name)
            XCTAssertEqual(decoded.collabObjJSON, exp["collab_obj_json"] as? String, name)
            XCTAssertEqual(decoded.paymentProfileJSON, exp["payment_profile_json"] as? String, name)
            XCTAssertEqual(decoded.paymentRequestJSON, exp["payment_request_json"] as? String, name)
            XCTAssertEqual(decoded.callMeJSON, exp["call_me_json"] as? String, name)

            XCTAssertEqual(try decoded.encodeJSON(), canonicalJSON, "canonical encode \(name)")
            XCTAssertEqual(try GroupV2BroadcastPayload.decode(try decoded.encode()), decoded, "roundtrip \(name)")
        }

        let invalid = try XCTUnwrap(section["invalid_payloads"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(invalid.count, 11)
        for entry in invalid {
            let name = try XCTUnwrap(entry["name"] as? String)
            let expectedError = try XCTUnwrap(entry["expected_error"] as? String)
            let rawJSON = try XCTUnwrap(entry["raw_json"] as? String)
            do {
                _ = try GroupV2BroadcastPayload.decode(Data(rawJSON.utf8))
                XCTFail("Expected GroupV2BroadcastPayload error(\(expectedError)) for \(name)")
            } catch let error as GroupsV2ValidationError {
                XCTAssertEqual(error.wireCode, expectedError, "Broadcast error mismatch for \(name)")
            }
        }

        // Encode-side strict validation.
        let emptyContent = GroupV2BroadcastPayload(
            messageID: "55555555-0000-4000-8000-000000000001",
            groupID: "10000000-0000-4000-8000-000000000001",
            senderID: "aaaaaaaa-0000-4000-8000-000000000001",
            senderDeviceID: "a1a1a1a1-0000-4000-8000-000000000011",
            epoch: 0,
            membershipRevision: 1,
            createdAtMs: 0,
            text: ""
        )
        XCTAssertThrowsError(try emptyContent.encode()) { error in
            XCTAssertEqual(error as? GroupsV2ValidationError, .emptyContent)
        }
    }

    func testGroupMediaGrantVectorsEnforceAttachmentValidationAndHistoryIsolation() throws {
        let root = try Self.loadVectors()
        let section = try XCTUnwrap(root["group_media_grant_vectors"] as? [String: Any])
        XCTAssertEqual(
            GroupMediaGrantPolicy.broadcastGrantTtlMs,
            (section["broadcast_grant_ttl_ms"] as? NSNumber)?.int64Value
        )

        let attachCases = try XCTUnwrap(section["broadcast_attachment_validation"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(attachCases.count, 8)
        for entry in attachCases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let attachmentIDs = try XCTUnwrap(entry["attachment_ids"] as? [String])
            let rawStates = try XCTUnwrap(entry["blob_states"] as? [String: String])
            var blobStates: [String: GroupMediaBlobState] = [:]
            for (k, v) in rawStates {
                blobStates[k] = try XCTUnwrap(GroupMediaBlobState(rawValue: v))
            }
            let res = GroupMediaGrantPolicy.validateBroadcastAttachments(
                attachmentIDs: attachmentIDs,
                mediaEnabled: try XCTUnwrap(entry["media_enabled"] as? Bool),
                mediaDraining: try XCTUnwrap(entry["media_draining"] as? Bool),
                blobStatesByID: blobStates
            )
            XCTAssertEqual(res.valid, entry["expected_valid"] as? Bool, "valid \(name)")
            XCTAssertEqual(res.httpStatus, (entry["expected_http_status"] as? NSNumber)?.intValue, "status \(name)")
            XCTAssertEqual(res.errorCode, entry["expected_error"] as? String, "error \(name)")
            XCTAssertEqual(
                res.canonicalBlobIDs,
                entry["expected_canonical_blob_ids"] as? [String],
                "canonicalIDs \(name)"
            )
        }

        let dlCases = try XCTUnwrap(section["download_authorization"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(dlCases.count, 10)
        for entry in dlCases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let reqObj = try XCTUnwrap(entry["request"] as? [String: Any])
            let grant: GroupMediaGrantRecord?
            if let gObj = reqObj["group_grant"] as? [String: Any] {
                grant = GroupMediaGrantRecord(
                    blobID: try XCTUnwrap(gObj["blob_id"] as? String),
                    groupID: try XCTUnwrap(gObj["group_id"] as? String),
                    epochFloor: try XCTUnwrap((gObj["epoch_floor"] as? NSNumber)?.intValue),
                    expiresAtMs: try XCTUnwrap((gObj["expires_at_ms"] as? NSNumber)?.int64Value)
                )
            } else {
                grant = nil
            }
            let req = GroupMediaDownloadRequest(
                blobExists: try XCTUnwrap(reqObj["blob_exists"] as? Bool),
                blobState: try XCTUnwrap(GroupMediaBlobState(rawValue: try XCTUnwrap(reqObj["blob_state"] as? String))),
                blobExpiresAtMs: try XCTUnwrap((reqObj["blob_expires_at_ms"] as? NSNumber)?.int64Value),
                ownerID: try XCTUnwrap(reqObj["owner_id"] as? String),
                ownerDeviceID: try XCTUnwrap(reqObj["owner_device_id"] as? String),
                ownerDeletedOrSuspended: try XCTUnwrap(reqObj["owner_deleted_or_suspended"] as? Bool),
                requesterID: try XCTUnwrap(reqObj["requester_id"] as? String),
                requesterDeviceID: try XCTUnwrap(reqObj["requester_device_id"] as? String),
                blockedBetweenOwnerAndRequester: try XCTUnwrap(
                    reqObj["blocked_between_owner_and_requester"] as? Bool
                ),
                groupGrant: grant,
                groupActive: try XCTUnwrap(reqObj["group_active"] as? Bool),
                requesterIsActiveMember: try XCTUnwrap(reqObj["requester_is_active_member"] as? Bool),
                requesterJoinedEpoch: (reqObj["requester_joined_epoch"] as? NSNumber)?.intValue,
                nowMs: try XCTUnwrap((reqObj["now_ms"] as? NSNumber)?.int64Value)
            )
            let decision = GroupMediaGrantPolicy.evaluateDownload(req)
            XCTAssertEqual(decision.allowed, entry["expected_allowed"] as? Bool, "allowed \(name)")
            XCTAssertEqual(
                decision.httpStatus,
                (entry["expected_http_status"] as? NSNumber)?.intValue,
                "status \(name)"
            )
            XCTAssertEqual(decision.errorCode, entry["expected_error"] as? String, "error \(name)")
        }
    }

    func testZipBombAndOversizedRawJSONBootstrapPacketsAreRejected() throws {
        let root = try Self.loadVectors()
        let section = try XCTUnwrap(root["zip_bomb_vectors"] as? [String: Any])
        XCTAssertEqual(
            BootstrapRosterPacket.maxDecompressedBytes,
            (section["max_decompressed_bytes"] as? NSNumber)?.intValue
        )
        let bombs = try XCTUnwrap(section["compressed_bombs"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(bombs.count, 2)
        for entry in bombs {
            let name = try XCTUnwrap(entry["name"] as? String)
            let expectedError = try XCTUnwrap(entry["expected_error"] as? String)
            let payload = Self.hexToData(try XCTUnwrap(entry["payload_hex"] as? String))
            XCTAssertGreaterThan(
                try XCTUnwrap((entry["decompressed_bytes"] as? NSNumber)?.intValue),
                BootstrapRosterPacket.maxDecompressedBytes
            )
            do {
                _ = try BootstrapRosterPacket.decodeAndVerify(payload)
                XCTFail("Expected zip bomb rejection(\(expectedError)) for \(name)")
            } catch let error as GroupsV2ValidationError {
                XCTAssertEqual(error.wireCode, expectedError, "Zip bomb error mismatch for \(name)")
            }
        }

        let rawSpec = try XCTUnwrap(section["raw_json_oversized"] as? [String: Any])
        let prefix = try XCTUnwrap(rawSpec["prefix"] as? String)
        let fillChar = try XCTUnwrap(rawSpec["fill_char"] as? String)
        let fillCount = try XCTUnwrap((rawSpec["fill_count"] as? NSNumber)?.intValue)
        let suffix = try XCTUnwrap(rawSpec["suffix"] as? String)
        let rawOversized = Data((prefix + String(repeating: fillChar, count: fillCount) + suffix).utf8)
        XCTAssertEqual(rawOversized.count, (rawSpec["total_bytes"] as? NSNumber)?.intValue)
        do {
            _ = try BootstrapRosterPacket.decodeAndVerify(rawOversized)
            XCTFail("Expected oversized raw JSON bootstrap rejection")
        } catch let error as GroupsV2ValidationError {
            XCTAssertEqual(error.wireCode, rawSpec["expected_error"] as? String)
        }
    }

    func testBooleanTypeConfusionVectorsRejectedInBootstrapAndCompactControls() throws {
        let root = try Self.loadVectors()
        let section = try XCTUnwrap(root["boolean_type_confusion_vectors"] as? [String: Any])

        let bsCases = try XCTUnwrap(section["bootstrap_packet_cases"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(bsCases.count, 5)
        for entry in bsCases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let expectedError = try XCTUnwrap(entry["expected_error"] as? String)
            let rawJSON = try XCTUnwrap(entry["raw_json"] as? String)
            do {
                _ = try BootstrapRosterPacket.decodeAndVerify(Data(rawJSON.utf8))
                XCTFail("Expected bootstrap type-confusion error(\(expectedError)) for \(name)")
            } catch let error as GroupsV2ValidationError {
                XCTAssertEqual(error.wireCode, expectedError, "Bootstrap confusion error mismatch for \(name)")
            }
        }

        let ctrlCases = try XCTUnwrap(section["compact_control_cases"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(ctrlCases.count, 7)
        for entry in ctrlCases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let expectedError = try XCTUnwrap(entry["expected_error"] as? String)
            let rawJSON = try XCTUnwrap(entry["raw_json"] as? String)
            let dict = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(rawJSON.utf8)) as? [String: Any])
            do {
                _ = try CompactGroupControl.fromJSON(dict)
                XCTFail("Expected control type-confusion error(\(expectedError)) for \(name)")
            } catch let error as GroupsV2ValidationError {
                XCTAssertEqual(error.wireCode, expectedError, "Control confusion error mismatch for \(name)")
            }
        }
    }

    func testForwardCompatUnknownFieldsVectorsMatchCanonicalContract() throws {
        let root = try Self.loadVectors()
        let section = try XCTUnwrap(root["forward_compat_unknown_fields_vectors"] as? [String: Any])

        let skdmCase = try XCTUnwrap(section["skdm_valid_with_unknown_fields"] as? [String: Any])
        let decodedSkdm = try GroupV2SKDMPayload.decode(Data(try XCTUnwrap(skdmCase["input_json"] as? String).utf8))
        XCTAssertEqual(try decodedSkdm.encodeJSON(), skdmCase["expected_canonical_json"] as? String)

        let bcastCases = try XCTUnwrap(section["broadcast_valid_with_unknown_fields"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(bcastCases.count, 2)
        for entry in bcastCases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let decoded = try GroupV2BroadcastPayload.decode(Data(try XCTUnwrap(entry["input_json"] as? String).utf8))
            XCTAssertEqual(try decoded.encodeJSON(), entry["expected_canonical_json"] as? String, name)
        }

        let emptyUnknown = try XCTUnwrap(
            section["broadcast_empty_text_only_unknown_structured_field"] as? [String: Any]
        )
        let emptyRaw = try XCTUnwrap(emptyUnknown["raw_json"] as? String)
        do {
            _ = try GroupV2BroadcastPayload.decode(Data(emptyRaw.utf8))
            XCTFail("Expected empty_content rejection for empty text with only unknown extension keys")
        } catch let error as GroupsV2ValidationError {
            XCTAssertEqual(error.wireCode, emptyUnknown["expected_error"] as? String)
        }

        let ctrlCase = try XCTUnwrap(section["compact_control_valid_with_unknown_fields"] as? [String: Any])
        let nextRoster = try GroupsV2ControlValidator.applyCompactControl(
            currentRoster: try Self.parseRoster(try XCTUnwrap(ctrlCase["current_roster"] as? [String: Any])),
            control: try CompactGroupControl.fromJSON(try XCTUnwrap(ctrlCase["control"] as? [String: Any])),
            authenticatedSender: try XCTUnwrap(ctrlCase["authenticated_sender"] as? String)
        )
        XCTAssertEqual(GroupsV2RosterHash.compute(roster: nextRoster), ctrlCase["expected_next_hash_b64"] as? String)

        let bsCase = try XCTUnwrap(section["bootstrap_packet_valid_with_unknown_fields"] as? [String: Any])
        let bsPacket = try BootstrapRosterPacket.decodeAndVerify(
            Data(try XCTUnwrap(bsCase["input_json"] as? String).utf8)
        )
        XCTAssertEqual(
            String(data: bsPacket.encodeRaw(), encoding: .utf8),
            bsCase["expected_canonical_raw_json"] as? String
        )
    }
}
