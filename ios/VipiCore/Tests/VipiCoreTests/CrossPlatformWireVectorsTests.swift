import Foundation
import VipiCore
import XCTest

/// Verifies every cross-platform golden wire vector in `qa/protocol/wire-vectors-v1.json`
/// (shared with Android `:core:test`) against VipiCore codecs, reducers, and validators.
final class CrossPlatformWireVectorsTests: XCTestCase {
    private static func loadVectors() throws -> [String: Any] {
        // Resolve relative to #filePath:
        // .../ios/VipiCore/Tests/VipiCoreTests/CrossPlatformWireVectorsTests.swift -> repo root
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
            .appendingPathComponent("wire-vectors-v1.json")
        let data = try Data(contentsOf: fixtureURL)
        return try XCTUnwrap(
            JSONSerialization.jsonObject(with: data) as? [String: Any],
            "Expected top-level JSON object in \(fixtureURL.path)"
        )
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

    // MARK: - 1. Collab CRDT: Canonical JSON, All 15 Valid Envelopes, Edge-Case Digest, 3-Way Merge, Adversarial

    func testCollabCanonicalJSONAll18GoldenVectors() throws {
        let root = try Self.loadVectors()
        let collab = try XCTUnwrap(root["collab_obj"] as? [String: Any])
        let cases = try XCTUnwrap(collab["canonical_json_cases"] as? [[String: Any]])
        XCTAssertEqual(cases.count, 18)

        let decoder = JSONDecoder()
        for entry in cases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let rawJSON = try XCTUnwrap(entry["raw_json"] as? String)
            let expected = try XCTUnwrap(entry["expected_canonical"] as? String)
            let value = try decoder.decode(CollabJsonValue.self, from: Data(rawJSON.utf8))
            XCTAssertEqual(value.canonicalJSONString, expected, "Canonical JSON mismatch for \(name)")
        }
    }

    func testCollabAll15ValidEnvelopesAndUppercaseHLCParity() throws {
        let root = try Self.loadVectors()
        let collab = try XCTUnwrap(root["collab_obj"] as? [String: Any])
        let envelopes = try XCTUnwrap(collab["valid_envelopes"] as? [[String: Any]])
        XCTAssertEqual(envelopes.count, 15)

        let decoder = JSONDecoder()
        for entry in envelopes {
            let name = try XCTUnwrap(entry["name"] as? String)
            let wireJSON = try XCTUnwrap(entry["wire_json"] as? String)
            let expectedDigest = try XCTUnwrap(entry["expected_digest"] as? String)
            let expectedLiveIDs = try XCTUnwrap(entry["expected_live_item_ids"] as? [String])
            let expectedKind = try XCTUnwrap(entry["kind"] as? String)
            let expectedOp = try XCTUnwrap(entry["op"] as? String)
            let expectedID = try XCTUnwrap(entry["id"] as? String)
            let expectedHLC = try XCTUnwrap(entry["hlc"] as? String)

            let decoded = try decoder.decode(VipiCollabPayload.self, from: Data(wireJSON.utf8))
            let validated = try XCTUnwrap(decoded.validated(), "Expected valid payload for \(name)")
            XCTAssertEqual(validated.kind.rawValue, expectedKind, name)
            XCTAssertEqual(validated.op.rawValue, expectedOp, name)
            XCTAssertEqual(validated.id, expectedID, name)
            XCTAssertEqual(validated.hlc, expectedHLC, name)

            let object = VipiCollabObject(
                version: validated.version,
                id: validated.id,
                kind: validated.kind,
                hlc: validated.hlc,
                title: validated.title,
                fields: validated.fields,
                items: validated.items,
                actorState: validated.actorState
            )
            XCTAssertEqual(VipiCollabReducer.computeDigest(for: object), expectedDigest, "Digest mismatch for \(name)")
            XCTAssertEqual(validated.digest, expectedDigest, "Wire digest mismatch for \(name)")
            XCTAssertEqual(object.orderedActiveItems().map(\.id), expectedLiveIDs, "Live items mismatch for \(name)")
        }

        // Uppercase actor8 in HLCs MUST normalize to lowercase before digesting (matching Android).
        let baseHlcLower = "1765670400000-0000-abcdef12"
        let baseHlcUpper = "1765670400000-0000-ABCDEF12"
        let lowerJSON = """
            {"version":1,"id":"a3333333-3333-4333-8333-333333333333","kind":"checklist","op":"create","hlc":"\(baseHlcLower)","title":"HLC Case","fields":{"flag":{"v":true,"hlc":"\(baseHlcLower)"}},"items":{"i1":{"rank":"a0","deleted":false,"hlc":"\(baseHlcLower)","data":{"text":"Milk"}}},"actor_state":{"11111111-1111-4111-8111-111111111111":{"claim:i1":{"v":true,"hlc":"\(baseHlcLower)"}}}}
            """
        let upperJSON = lowerJSON.replacingOccurrences(of: baseHlcLower, with: baseHlcUpper)
        let lowerObj = try XCTUnwrap(
            VipiCollabReducer.merge(
                local: nil,
                incoming: try decoder.decode(VipiCollabPayload.self, from: Data(lowerJSON.utf8))
            )
        )
        let upperObj = try XCTUnwrap(
            VipiCollabReducer.merge(
                local: nil,
                incoming: try decoder.decode(VipiCollabPayload.self, from: Data(upperJSON.utf8))
            )
        )
        XCTAssertEqual(upperObj.hlc, baseHlcLower)
        XCTAssertEqual(upperObj.digest, lowerObj.digest)
    }

    func testCollabCanonicalDigestEdgeCaseEnvelopeMatchesD4ED42F9() throws {
        let root = try Self.loadVectors()
        let collab = try XCTUnwrap(root["collab_obj"] as? [String: Any])
        let edge = try XCTUnwrap(collab["canonical_digest_edge_case_envelope"] as? [String: Any])
        let expectedDigest = try XCTUnwrap(edge["expected_digest"] as? String)
        XCTAssertEqual(expectedDigest, "d4ed42f9")

        let rawWire = try XCTUnwrap(edge["raw_noncanonical_wire_json"] as? String)
        let canonWire = try XCTUnwrap(edge["canonical_wire_json"] as? String)
        let decoder = JSONDecoder()

        for (label, json) in [("raw", rawWire), ("canonical", canonWire)] {
            let payload = try XCTUnwrap(
                try decoder.decode(VipiCollabPayload.self, from: Data(json.utf8)).validated(),
                "Expected valid edge envelope for \(label)"
            )
            let merged = try XCTUnwrap(VipiCollabReducer.merge(local: nil, incoming: payload))
            XCTAssertEqual(merged.digest, expectedDigest, "Edge digest mismatch for \(label)")
        }
    }

    func testCollabThreeWayCommutativeMergeAllPermutations() throws {
        let root = try Self.loadVectors()
        let collab = try XCTUnwrap(root["collab_obj"] as? [String: Any])
        let scenarios = try XCTUnwrap(collab["merge_scenarios"] as? [[String: Any]])
        XCTAssertFalse(scenarios.isEmpty)

        let decoder = JSONDecoder()
        for scenario in scenarios {
            let name = try XCTUnwrap(scenario["name"] as? String)
            let base = try decoder.decode(
                VipiCollabPayload.self, from: Data(try XCTUnwrap(scenario["base_wire_json"] as? String).utf8))
            let baseSender = try XCTUnwrap(scenario["base_sender_id"] as? String)
            let patchA = try decoder.decode(
                VipiCollabPayload.self, from: Data(try XCTUnwrap(scenario["patch_a_wire_json"] as? String).utf8))
            let senderA = try XCTUnwrap(scenario["patch_a_sender_id"] as? String)
            let patchB = try decoder.decode(
                VipiCollabPayload.self, from: Data(try XCTUnwrap(scenario["patch_b_wire_json"] as? String).utf8))
            let senderB = try XCTUnwrap(scenario["patch_b_sender_id"] as? String)
            let expectedDigest = try XCTUnwrap(scenario["expected_merged_digest"] as? String)
            let expectedLive = try XCTUnwrap(scenario["expected_live_item_ids"] as? [String])
            let expectedActors = Set(try XCTUnwrap(scenario["expected_actor_state_keys"] as? [String]))

            let ops: [(VipiCollabPayload, String)] = [(base, baseSender), (patchA, senderA), (patchB, senderB)]
            let orders = [[0, 1, 2], [0, 2, 1], [1, 0, 2], [1, 2, 0], [2, 0, 1], [2, 1, 0]]
            for order in orders {
                var acc: VipiCollabObject?
                for idx in order {
                    acc = VipiCollabReducer.merge(
                        local: acc, incoming: ops[idx].0, authenticatedSenderID: ops[idx].1)
                }
                let finalObj = try XCTUnwrap(acc, "\(name) order \(order)")
                XCTAssertEqual(finalObj.digest, expectedDigest, "\(name) order \(order)")
                XCTAssertEqual(finalObj.orderedActiveItems().map(\.id), expectedLive, "\(name) order \(order)")
                XCTAssertEqual(Set(finalObj.actorState.keys), expectedActors, "\(name) order \(order)")
            }
        }
    }

    func testCollabAdversarialCasesAndFractionalRankBounds() throws {
        let root = try Self.loadVectors()
        let collab = try XCTUnwrap(root["collab_obj"] as? [String: Any])
        let adv = try XCTUnwrap(collab["adversarial_cases"] as? [String: Any])
        let decoder = JSONDecoder()

        // 1. Forged actor_state on create/patch/snapshot
        let forgedCases = try XCTUnwrap(adv["forged_actor_state"] as? [[String: Any]])
        XCTAssertEqual(forgedCases.count, 3)
        for entry in forgedCases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let sender = try XCTUnwrap(entry["authenticated_sender_id"] as? String)
            let wire = try XCTUnwrap(entry["incoming_wire_json"] as? String)
            let expectedSurviving = Set(try XCTUnwrap(entry["expected_surviving_actor_keys"] as? [String]))
            let expectedStripped = try XCTUnwrap(entry["expected_stripped_actor_keys"] as? [String])
            let expectedDigest = try XCTUnwrap(entry["expected_sanitized_digest"] as? String)

            let payload = try decoder.decode(VipiCollabPayload.self, from: Data(wire.utf8))
            let merged = try XCTUnwrap(
                VipiCollabReducer.merge(local: nil, incoming: payload, authenticatedSenderID: sender), name)
            XCTAssertEqual(Set(merged.actorState.keys), expectedSurviving, name)
            for victim in expectedStripped {
                XCTAssertNil(merged.actorState[victim], "\(name) leaked victim \(victim)")
            }
            XCTAssertEqual(merged.digest, expectedDigest, name)
        }

        // 2. TabSplit debtor tampering on patch & snapshot
        let tamperCases = try XCTUnwrap(adv["tab_split_debtor_tampering"] as? [[String: Any]])
        XCTAssertEqual(tamperCases.count, 2)
        for entry in tamperCases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let baseWire = try XCTUnwrap(entry["base_wire_json"] as? String)
            let baseCreditor = try XCTUnwrap(entry["base_creditor_id"] as? String)
            let sender = try XCTUnwrap(entry["authenticated_sender_id"] as? String)
            let attackWire = try XCTUnwrap(entry["attack_wire_json"] as? String)

            let basePayload = try decoder.decode(VipiCollabPayload.self, from: Data(baseWire.utf8))
            let attackPayload = try decoder.decode(VipiCollabPayload.self, from: Data(attackWire.utf8))
            let baseObj = try XCTUnwrap(
                VipiCollabReducer.merge(local: nil, incoming: basePayload, authenticatedSenderID: baseCreditor))
            let merged = try XCTUnwrap(
                VipiCollabReducer.merge(local: baseObj, incoming: attackPayload, authenticatedSenderID: sender), name)

            XCTAssertEqual(
                merged.fields["creditor_id"]?.v.stringValue, try XCTUnwrap(entry["expected_creditor_id"] as? String),
                name)
            XCTAssertEqual(
                merged.fields["total_minor"]?.v,
                .int(try XCTUnwrap((entry["expected_total_minor"] as? NSNumber)?.int64Value)),
                name
            )
            XCTAssertEqual(
                merged.fields["currency"]?.v.stringValue, try XCTUnwrap(entry["expected_currency"] as? String), name)
            XCTAssertEqual(merged.title, try XCTUnwrap(entry["expected_title"] as? String), name)
            XCTAssertEqual(
                merged.items["share:\(sender)"]?.data["amount_minor"],
                .int(try XCTUnwrap((entry["expected_debtor_share_minor"] as? NSNumber)?.int64Value)),
                name
            )
            XCTAssertEqual(
                Set(merged.actorState.keys), Set(try XCTUnwrap(entry["expected_actor_state_keys"] as? [String])), name)
            XCTAssertEqual(
                merged.actorState[sender]?["payment_status"]?.v.stringValue,
                try XCTUnwrap(entry["expected_debtor_payment_status"] as? String), name)
            XCTAssertEqual(
                merged.actorState[sender]?["rail"]?.v.stringValue,
                try XCTUnwrap(entry["expected_debtor_rail"] as? String), name)
            XCTAssertEqual(merged.digest, try XCTUnwrap(entry["expected_merged_digest"] as? String), name)
        }

        // 3. Spoofed initial creditor rejected when local == nil
        let spoof = try XCTUnwrap(adv["tab_split_spoofed_initial_creditor"] as? [String: Any])
        let spoofSender = try XCTUnwrap(spoof["authenticated_sender_id"] as? String)
        let spoofWire = try XCTUnwrap(spoof["incoming_wire_json"] as? String)
        let spoofPayload = try decoder.decode(VipiCollabPayload.self, from: Data(spoofWire.utf8))
        XCTAssertNil(VipiCollabReducer.merge(local: nil, incoming: spoofPayload, authenticatedSenderID: spoofSender))

        // 4. Fractional rank bounds & clamping
        let ranks = try XCTUnwrap(adv["fractional_rank_bounds"] as? [String: Any])
        XCTAssertEqual(FractionalIndex.maxRankLength, try XCTUnwrap(ranks["max_rank_length"] as? Int))
        for valid in try XCTUnwrap(ranks["valid_ranks"] as? [String]) {
            XCTAssertTrue(FractionalIndex.isValid(valid), "Expected valid rank: \(valid)")
        }
        for invalid in try XCTUnwrap(ranks["invalid_ranks"] as? [String]) {
            XCTAssertFalse(FractionalIndex.isValid(invalid), "Expected invalid rank: \(invalid)")
        }
        let overlong = try XCTUnwrap(ranks["overlong_rank_wire_item"] as? [String: Any])
        let overlongPayload = try decoder.decode(
            VipiCollabPayload.self, from: Data(try XCTUnwrap(overlong["wire_json"] as? String).utf8))
        XCTAssertNil(overlongPayload.validated())

        for clamp in try XCTUnwrap(ranks["between_clamping_cases"] as? [[String: Any]]) {
            let name = try XCTUnwrap(clamp["name"] as? String)
            let before = clamp["before"] as? String
            let after = clamp["after"] as? String
            let maxLen = try XCTUnwrap(clamp["expected_max_length"] as? Int)
            let result = FractionalIndex.between(before, after)
            XCTAssertTrue(FractionalIndex.isValid(result), "\(name) produced invalid rank: \(result)")
            XCTAssertLessThanOrEqual(result.count, maxLen, "\(name) exceeded max length \(maxLen)")
            if before == nil, let after, after.count > 1 {
                XCTAssertLessThan(result, after, "\(name) must be strictly < after")
            }
        }
        // Explicit regression: generateBefore("00") MUST return < "00" (never "0V" > "00")!
        let beforeDoubleZero = FractionalIndex.between(nil, "00")
        XCTAssertTrue(FractionalIndex.isValid(beforeDoubleZero))
        XCTAssertLessThan(beforeDoubleZero, "00")

        // 5. Invalid envelopes
        let invalidEnvelopes = try XCTUnwrap(adv["invalid_envelopes"] as? [[String: Any]])
        XCTAssertEqual(invalidEnvelopes.count, 6)
        for entry in invalidEnvelopes {
            let name = try XCTUnwrap(entry["name"] as? String)
            let wire = try XCTUnwrap(entry["wire_json"] as? String)
            let decoded = try? decoder.decode(VipiCollabPayload.self, from: Data(wire.utf8))
            XCTAssertNil(decoded?.validated(), "Expected invalid envelope \(name) to be rejected")
        }
    }

    // MARK: - 2. Payment Profile, Handle Validation, Deep Links & Payment Request

    func testPaymentProfileHandleValidationDeepLinksAndRequests() throws {
        let root = try Self.loadVectors()
        let payment = try XCTUnwrap(root["payment_profile"] as? [String: Any])
        let decoder = JSONDecoder()

        XCTAssertEqual(PeerPaymentProfile.maxRails, try XCTUnwrap(payment["max_rails"] as? Int))
        XCTAssertEqual(
            Set(PaymentRailKind.allCases.map(\.rawValue)),
            Set(try XCTUnwrap(payment["supported_rail_kinds"] as? [String]))
        )
        XCTAssertEqual(
            Set(PaymentRailKind.allCases.filter(\.isCopyOnly).map(\.rawValue)),
            Set(try XCTUnwrap(payment["copy_only_rail_kinds"] as? [String]))
        )
        XCTAssertEqual(
            Set(PaymentRailKind.allCases.filter { !$0.isCopyOnly }.map(\.rawValue)),
            Set(try XCTUnwrap(payment["linkable_rail_kinds"] as? [String]))
        )

        // Valid profiles
        for entry in try XCTUnwrap(payment["valid_profiles"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let wire = try XCTUnwrap(entry["wire_json"] as? String)
            let profile = try XCTUnwrap(
                try decoder.decode(PeerPaymentProfile.self, from: Data(wire.utf8)).validated(), name)
            XCTAssertEqual(profile.revision, (entry["expected_revision"] as? NSNumber)?.int64Value, name)
            XCTAssertEqual(profile.defaultCurrency, try XCTUnwrap(entry["expected_default_currency"] as? String), name)
            XCTAssertEqual(profile.isEmpty, try XCTUnwrap(entry["expected_is_cleared"] as? Bool), name)
            let expectedRails = try XCTUnwrap(entry["expected_rails"] as? [[String: Any]])
            XCTAssertEqual(profile.rails.count, expectedRails.count, name)
            for (actual, exp) in zip(profile.rails, expectedRails) {
                XCTAssertEqual(actual.kind.rawValue, exp["kind"] as? String, name)
                XCTAssertEqual(actual.handle, exp["handle"] as? String, name)
                XCTAssertEqual(actual.currency, exp["currency"] as? String, name)
                XCTAssertEqual(actual.priority, exp["priority"] as? Int, name)
            }
        }

        // Partial invalid rails
        for entry in try XCTUnwrap(payment["partial_invalid_rail_cases"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let wire = try XCTUnwrap(entry["wire_json"] as? String)
            let profile = try XCTUnwrap(
                try decoder.decode(PeerPaymentProfile.self, from: Data(wire.utf8)).validated(), name)
            let expectedRails = try XCTUnwrap(entry["expected_rails"] as? [[String: Any]])
            XCTAssertEqual(profile.rails.count, expectedRails.count, name)
            for (actual, exp) in zip(profile.rails, expectedRails) {
                XCTAssertEqual(actual.kind.rawValue, exp["kind"] as? String, name)
                XCTAssertEqual(actual.handle, exp["handle"] as? String, name)
                XCTAssertEqual(actual.currency, exp["currency"] as? String, name)
                XCTAssertEqual(actual.priority, exp["priority"] as? Int, name)
            }
        }

        // Invalid profiles
        for entry in try XCTUnwrap(payment["invalid_profiles"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let wire = try XCTUnwrap(entry["wire_json"] as? String)
            let decoded = try? decoder.decode(PeerPaymentProfile.self, from: Data(wire.utf8))
            XCTAssertNil(decoded?.validated(), "Expected invalid profile \(name) rejected")
        }

        // Handle validation cases
        let handleCases = try XCTUnwrap(payment["handle_validation_cases"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(handleCases.count, 30)
        for entry in handleCases {
            let kindRaw = try XCTUnwrap(entry["kind"] as? String)
            let kind = try XCTUnwrap(PaymentRailKind(rawValue: kindRaw))
            let input = try XCTUnwrap(entry["user_input"] as? String)
            let expected = entry["expected_normalized"] as? String
            XCTAssertEqual(
                PaymentHandleValidator.normalizeAndValidate(input, kind: kind),
                expected,
                "Handle validation mismatch for \(kindRaw): \(input)"
            )
        }

        // Deep links
        for entry in try XCTUnwrap(payment["deep_link_cases"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let railObj = try XCTUnwrap(entry["rail"] as? [String: Any])
            let kind = try XCTUnwrap(PaymentRailKind(rawValue: try XCTUnwrap(railObj["kind"] as? String)))
            let rail = PaymentRail(
                kind: kind,
                handle: try XCTUnwrap(railObj["handle"] as? String),
                currency: try XCTUnwrap(railObj["currency"] as? String),
                priority: try XCTUnwrap(railObj["priority"] as? Int)
            )
            let amountMinor = try XCTUnwrap((entry["amount_minor"] as? NSNumber)?.int64Value)
            let currency = try XCTUnwrap(entry["currency"] as? String)
            let memo = try XCTUnwrap(entry["memo"] as? String)
            let expectedCopyOnly = try XCTUnwrap(entry["expected_is_copy_only"] as? Bool)
            let expectedURL = entry["expected_deep_link_url"] as? String

            let action = try XCTUnwrap(
                PaymentDeepLinkBuilder.buildAction(
                    rail: rail, amountMinor: amountMinor, currency: currency, memo: memo),
                name
            )
            XCTAssertEqual(action.isCopyOnly, expectedCopyOnly, name)
            XCTAssertEqual(action.url?.absoluteString, expectedURL, name)
            if let fallback = entry["expected_venmo_fallback_web_url"] as? String {
                XCTAssertEqual(action.fallbackWebURL?.absoluteString, fallback, name)
            }
        }

        // Payment requests
        let reqSection = try XCTUnwrap(root["payment_request"] as? [String: Any])
        for entry in try XCTUnwrap(reqSection["valid_requests"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let wire = try XCTUnwrap(entry["wire_json"] as? String)
            let authSender = try XCTUnwrap(entry["authenticated_sender_id"] as? String)
            let req = try XCTUnwrap(
                try decoder.decode(PaymentRequestPayload.self, from: Data(wire.utf8)).validated(), name)
            XCTAssertEqual(req.splitID, try XCTUnwrap(entry["expected_split_id"] as? String), name)
            XCTAssertEqual(req.groupID, entry["expected_group_id"] as? String, name)
            XCTAssertEqual(req.title, try XCTUnwrap(entry["expected_title"] as? String), name)
            XCTAssertEqual(req.amountMinor, (entry["expected_amount_minor"] as? NSNumber)?.int64Value, name)
            XCTAssertEqual(req.currency, try XCTUnwrap(entry["expected_currency"] as? String), name)
            XCTAssertEqual(req.memo, try XCTUnwrap(entry["expected_memo"] as? String), name)
            XCTAssertEqual(req.creditorID, try XCTUnwrap(entry["expected_creditor_id"] as? String), name)
            XCTAssertEqual(
                req.creditorID == authSender, try XCTUnwrap(entry["expected_creditor_matches_sender"] as? Bool), name)
            let expectedRails = try XCTUnwrap(entry["expected_creditor_rails"] as? [[String: Any]])
            XCTAssertEqual(req.creditorRails.count, expectedRails.count, name)
        }
        for entry in try XCTUnwrap(reqSection["spoofed_creditor_cases"] as? [[String: Any]]) {
            let wire = try XCTUnwrap(entry["wire_json"] as? String)
            let authSender = try XCTUnwrap(entry["authenticated_sender_id"] as? String)
            let req = try XCTUnwrap(try decoder.decode(PaymentRequestPayload.self, from: Data(wire.utf8)).validated())
            XCTAssertNotEqual(req.creditorID, authSender)
        }
        for entry in try XCTUnwrap(reqSection["invalid_requests"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let wire = try XCTUnwrap(entry["wire_json"] as? String)
            let decoded = try? decoder.decode(PaymentRequestPayload.self, from: Data(wire.utf8))
            XCTAssertNil(decoded?.validated(), "Expected invalid payment_request \(name) rejected")
        }
    }

    // MARK: - 3. Call Me, Call Signal, VipiHealthPacket & SdpAudioPolicy

    func testCallMeCallSignalHealthPacketAndSdpPolicyVectors() throws {
        let root = try Self.loadVectors()
        let decoder = JSONDecoder()

        // Call Me
        let callMe = try XCTUnwrap(root["call_me"] as? [String: Any])
        XCTAssertEqual(CallMePayload.maxTopicLength, try XCTUnwrap(callMe["max_topic_length"] as? Int))
        XCTAssertEqual(CallMePayload.maxDelayMinutes, try XCTUnwrap(callMe["max_delay_min"] as? Int))
        XCTAssertEqual(CallMePayload.urgentCooldownMs, (callMe["urgent_cooldown_ms"] as? NSNumber)?.int64Value)
        XCTAssertEqual(CallMeTimingPreset.in20Min.ttlMs, 22_800_000)
        XCTAssertEqual(CallMeTimingPreset.after1Hr.ttlMs, 25_200_000)

        for entry in try XCTUnwrap(callMe["valid_payloads"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let wire = try XCTUnwrap(entry["wire_json"] as? String)
            let decoded = try XCTUnwrap(
                try decoder.decode(CallMePayload.self, from: Data(wire.utf8)).validated(), name)
            XCTAssertEqual(decoded.id, try XCTUnwrap(entry["expected_id"] as? String), name)
            XCTAssertEqual(decoded.action.rawValue, try XCTUnwrap(entry["expected_action"] as? String), name)
            XCTAssertEqual(decoded.urgency.rawValue, try XCTUnwrap(entry["expected_urgency"] as? String), name)
            XCTAssertEqual(decoded.window.rawValue, try XCTUnwrap(entry["expected_window"] as? String), name)
            XCTAssertEqual(decoded.delayMin, entry["expected_delay_min"] as? Int, name)
            XCTAssertEqual(decoded.expiresAtMs, (entry["expected_expires_at_ms"] as? NSNumber)?.int64Value, name)
            XCTAssertEqual(decoded.topic, entry["expected_topic"] as? String, name)
            XCTAssertEqual(decoded.shouldSendSilently, try XCTUnwrap(entry["expected_silent_on_wire"] as? Bool), name)
        }
        for entry in try XCTUnwrap(callMe["sanitization_cases"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let wire = try XCTUnwrap(entry["wire_json"] as? String)
            let decoded = try XCTUnwrap(
                try decoder.decode(CallMePayload.self, from: Data(wire.utf8)).validated(), name)
            if entry.keys.contains("expected_topic") {
                XCTAssertEqual(decoded.topic, entry["expected_topic"] as? String, name)
            }
            if let expectedLen = entry["expected_topic_length"] as? Int {
                XCTAssertEqual(decoded.topic?.count, expectedLen, name)
            }
            if let expectedDelay = entry["expected_delay_min"] as? Int {
                XCTAssertEqual(decoded.delayMin, expectedDelay, name)
            }
        }
        XCTAssertEqual(CallMePayload.sanitizeTopic("Hello\nworld"), "Hello world")
        for entry in try XCTUnwrap(callMe["invalid_payloads"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let wire = try XCTUnwrap(entry["wire_json"] as? String)
            let decoded = try? decoder.decode(CallMePayload.self, from: Data(wire.utf8))
            XCTAssertNil(decoded?.validated(), "Expected invalid call_me \(name) rejected")
        }

        // Call Signal
        let sigSection = try XCTUnwrap(root["call_signal"] as? [String: Any])
        let bounds = try XCTUnwrap(sigSection["bounds"] as? [String: Any])
        XCTAssertEqual(CallSignalPayload.currentVersion, bounds["version"] as? Int)
        XCTAssertEqual(CallSignalPayload.offerMaxAgeMs, (bounds["offer_max_age_ms"] as? NSNumber)?.int64Value)
        XCTAssertEqual(CallSignalPayload.maxFutureSkewMs, (bounds["max_future_skew_ms"] as? NSNumber)?.int64Value)
        XCTAssertEqual(CallSignalPayload.maxSdpUtf8Bytes, bounds["max_sdp_utf8_bytes"] as? Int)
        XCTAssertEqual(CallSignalPayload.maxClipBase64Bytes, bounds["max_clip_base64_bytes"] as? Int)
        XCTAssertEqual(CallSignalPayload.minClipDurationMs, bounds["min_clip_duration_ms"] as? Int)
        XCTAssertEqual(CallSignalPayload.maxClipDurationMs, bounds["max_clip_duration_ms"] as? Int)
        XCTAssertEqual(IceCandidatePayload.maxCandidateUtf8Bytes, bounds["max_ice_candidate_utf8_bytes"] as? Int)
        XCTAssertEqual(IceCandidatePayload.maxSdpMidUtf8Bytes, bounds["max_ice_sdp_mid_utf8_bytes"] as? Int)
        XCTAssertEqual(IceCandidatePayload.maxMLineIndex, Int32(try XCTUnwrap(bounds["max_ice_m_line_index"] as? Int)))

        for entry in try XCTUnwrap(sigSection["valid_signals"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let wire = try XCTUnwrap(entry["wire_json"] as? String)
            let sig = try XCTUnwrap(
                try decoder.decode(CallSignalPayload.self, from: Data(wire.utf8)).validated(), name)
            XCTAssertEqual(sig.type.rawValue, try XCTUnwrap(entry["type"] as? String), name)
            XCTAssertEqual(sig.shouldSendSilently, try XCTUnwrap(entry["expected_silent"] as? Bool), name)
            XCTAssertEqual(
                sig.transportUrgency == "call",
                try XCTUnwrap(entry["expected_requires_call_urgency"] as? Bool),
                name
            )
        }
        for entry in try XCTUnwrap(sigSection["offer_staleness_cases"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let sentAt = try XCTUnwrap((entry["sent_at_ms"] as? NSNumber)?.int64Value)
            let nowMs = try XCTUnwrap((entry["now_ms"] as? NSNumber)?.int64Value)
            let expectedStale = try XCTUnwrap(entry["expected_is_stale"] as? Bool)
            let offer = CallSignalPayload.makeOffer(callID: UUID(), sdp: "v=0\r\n", sentAtMs: sentAt)
            XCTAssertEqual(offer.isOfferStale(nowMs: nowMs), expectedStale, name)
        }
        for entry in try XCTUnwrap(sigSection["invalid_signals"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let wire = try XCTUnwrap(entry["wire_json"] as? String)
            let decoded = try? decoder.decode(CallSignalPayload.self, from: Data(wire.utf8))
            XCTAssertNil(decoded?.validated(), "Expected invalid call_signal \(name) rejected")
        }
        // Clip MIME allowlist parity (exact 5 values)
        XCTAssertEqual(
            CallSignalPayload.allowedClipMimes,
            Set(["audio/mp4", "audio/aac", "audio/ogg", "audio/opus", "audio/webm"])
        )
        for mime in CallSignalPayload.allowedClipMimes {
            let ok = CallSignalPayload.makeInstantClip(
                callID: UUID(), audioData: Data([1, 2, 3]), durationMs: 500, mime: mime, sentAtMs: 1_765_670_400_000)
            XCTAssertNotNil(ok.validated(), "Expected MIME \(mime) allowed")
        }
        for badMime in ["audio/wav", "video/mp4", "application/octet-stream", "text/plain"] {
            let bad = CallSignalPayload.makeInstantClip(
                callID: UUID(), audioData: Data([1, 2, 3]), durationMs: 500, mime: badMime, sentAtMs: 1_765_670_400_000)
            XCTAssertNil(bad.validated(), "Expected MIME \(badMime) rejected")
        }

        // VipiHealthPacket
        let health = try XCTUnwrap(root["vipi_health_packet"] as? [String: Any])
        for entry in try XCTUnwrap(health["valid_packets"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let hex = try XCTUnwrap(entry["hex"] as? String)
            let b64 = try XCTUnwrap(entry["base64"] as? String)
            let bytes = try XCTUnwrap(entry["bytes"] as? [Int]).map { UInt8($0) }
            let fields = try XCTUnwrap(entry["fields"] as? [String: Any])

            let rawData = Self.hexToData(hex)
            XCTAssertEqual(rawData, Data(bytes), name)
            XCTAssertEqual(rawData.base64EncodedString(), b64, name)
            let packet = try XCTUnwrap(VipiHealthPacket.decode(rawData), name)
            XCTAssertEqual(packet.flags.rawValue, UInt8(try XCTUnwrap(fields["flags_byte"] as? Int)), name)
            XCTAssertEqual(packet.flags.contains(.localVad), fields["local_vad"] as? Bool, name)
            XCTAssertEqual(packet.flags.contains(.localMuted), fields["local_muted"] as? Bool, name)
            XCTAssertEqual(packet.flags.contains(.btRoute), fields["bt_route"] as? Bool, name)
            XCTAssertEqual(packet.flags.contains(.zeroPcmFault), fields["zero_pcm_fault"] as? Bool, name)
            XCTAssertEqual(packet.seq, (fields["seq"] as? NSNumber)?.uint32Value, name)
            XCTAssertEqual(packet.echoSeq, (fields["echo_seq"] as? NSNumber)?.uint32Value, name)
            XCTAssertEqual(packet.rxAudioPkts500ms, (fields["rx_audio_pkts_500ms"] as? NSNumber)?.uint16Value, name)
            XCTAssertEqual(packet.rxLossPermille, (fields["rx_loss_permille"] as? NSNumber)?.uint16Value, name)
            XCTAssertEqual(packet.concealedMs500ms, (fields["concealed_ms_500ms"] as? NSNumber)?.uint16Value, name)
            XCTAssertEqual(packet.rttMs, (fields["rtt_ms"] as? NSNumber)?.uint16Value, name)
            XCTAssertEqual(packet.sentMonoMs, (fields["sent_mono_ms"] as? NSNumber)?.uint32Value, name)
            XCTAssertEqual(packet.encode(), rawData, "\(name) round-trip bytes")
        }
        // Reserved bits 4..7 MUST be masked off on decode & re-encode (`flags & 0x0F`).
        var reservedBytes = [UInt8](Self.hexToData("5648010f01020304050607080019012c0190007811223344"))
        reservedBytes[3] = 0xF5
        let maskedPacket = try XCTUnwrap(VipiHealthPacket.decode(Data(reservedBytes)))
        XCTAssertEqual(maskedPacket.flags.rawValue, 0x05)
        XCTAssertEqual([UInt8](maskedPacket.encode())[3], 0x05)

        for entry in try XCTUnwrap(health["invalid_packets"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let hex = try XCTUnwrap(entry["hex"] as? String)
            XCTAssertNil(VipiHealthPacket.decode(Self.hexToData(hex)), "Expected invalid health packet \(name)")
        }

        // SDP Audio Policy & DTLS Fingerprint
        let sdpSection = try XCTUnwrap(root["sdp_audio_policy"] as? [String: Any])
        let sdpConsts = try XCTUnwrap(sdpSection["constants"] as? [String: Any])
        XCTAssertEqual(SdpAudioPolicy.defaultPtimeMs, sdpConsts["default_ptime_ms"] as? Int)
        XCTAssertEqual(SdpAudioPolicy.normalOpusBitrateBps, sdpConsts["default_opus_bitrate_bps"] as? Int)
        XCTAssertEqual(SdpAudioPolicy.resilientOpusBitrateBps, sdpConsts["resilient_opus_bitrate_bps"] as? Int)
        XCTAssertEqual(SdpAudioPolicy.redOpusBitrateBps, 48_000)
        XCTAssertEqual(
            SdpAudioPolicy.redLossThresholdPercent, (sdpConsts["red_loss_threshold_percent"] as? NSNumber)?.doubleValue)

        for entry in try XCTUnwrap(sdpSection["policy_cases"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let input = try XCTUnwrap(entry["input_sdp"] as? String)
            let enableRed = try XCTUnwrap(entry["enable_red"] as? Bool)
            let weakSignal = try XCTUnwrap(entry["weak_signal"] as? Bool)
            let lossPct = try XCTUnwrap((entry["packet_loss_percent"] as? NSNumber)?.doubleValue)

            let output = SdpAudioPolicy.applyAudioPolicy(input, enableRed: enableRed, weakSignal: weakSignal)
            let outputByLoss = SdpAudioPolicy.configureAudioSdp(
                input, packetLossPercent: lossPct, spottyTier1: weakSignal)
            XCTAssertEqual(output, outputByLoss, name)

            if let expectedFull = entry["expected_output_sdp"] as? String {
                XCTAssertEqual(output, expectedFull, name)
            }
            if let required = entry["expected_required_lines"] as? [String] {
                for line in required {
                    XCTAssertTrue(output.contains(line), "\(name) missing \(line)")
                }
            }
            if enableRed {
                XCTAssertTrue(output.contains("maxaveragebitrate=48000"), "\(name) must set 48000 bps with RED")
            }
            let lines = output.components(separatedBy: "\r\n")
            let ptimeIdx = try XCTUnwrap(lines.firstIndex(of: "a=ptime:20"), name)
            if let afterLine = entry["expected_ptime_after_line"] as? String {
                let afterIdx = try XCTUnwrap(lines.firstIndex(of: afterLine), name)
                XCTAssertGreaterThan(ptimeIdx, afterIdx, name)
            }
            if let beforeLine = entry["expected_ptime_before_line"] as? String {
                let beforeIdx = try XCTUnwrap(lines.firstIndex(of: beforeLine), name)
                XCTAssertLessThan(ptimeIdx, beforeIdx, name)
            }
        }

        // Relocate misplaced pre-existing a=ptime: before c=/b=/k= AND insert RED directly before Opus.
        let misplacedPtimeSdp = [
            "v=0",
            "m=audio 9 UDP/TLS/RTP/SAVPF 9 111 103",
            "a=ptime:40",
            "c=IN IP4 0.0.0.0",
            "b=AS:64",
            "k=clear:test",
            "a=rtpmap:9 G722/8000",
            "a=rtpmap:111 opus/48000/2",
            "a=rtpmap:103 telephone-event/48000",
            ""
        ].joined(separator: "\r\n")
        let fixedSdp = SdpAudioPolicy.applyAudioPolicy(misplacedPtimeSdp, enableRed: true, weakSignal: false)
        let fixedLines = fixedSdp.components(separatedBy: "\r\n")
        XCTAssertEqual(fixedLines[1], "m=audio 9 UDP/TLS/RTP/SAVPF 9 63 111 103")
        XCTAssertGreaterThan(
            try XCTUnwrap(fixedLines.firstIndex(of: "a=ptime:20")),
            try XCTUnwrap(fixedLines.firstIndex(of: "k=clear:test"))
        )

        // DTLS fingerprint golden + SHA-384/SHA-512/invalid tests
        for entry in try XCTUnwrap(sdpSection["dtls_fingerprint_cases"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let sdp = try XCTUnwrap(entry["sdp"] as? String)
            XCTAssertEqual(
                SdpAudioPolicy.extractDtlsFingerprint(from: sdp), entry["expected_full_normalized"] as? String, name)
            XCTAssertEqual(
                SdpAudioPolicy.shortFingerprintPrefix(from: sdp), entry["expected_short_prefix"] as? String, name)
        }
        let sha384Hex = Array(repeating: "ab", count: 48).joined(separator: ":")
        let sha512Hex = Array(repeating: "cd", count: 64).joined(separator: ":")
        XCTAssertEqual(
            SdpAudioPolicy.extractDtlsFingerprint(from: "v=0\r\na=fingerprint:sha-384 \(sha384Hex)\r\n"),
            "sha-384 \(sha384Hex.uppercased())"
        )
        XCTAssertEqual(
            SdpAudioPolicy.extractDtlsFingerprint(from: "v=0\r\na=fingerprint:sha-512 \(sha512Hex)\r\n"),
            "sha-512 \(sha512Hex.uppercased())"
        )
        XCTAssertNil(SdpAudioPolicy.extractDtlsFingerprint(from: "v=0\r\na=fingerprint:sha-256 \(sha384Hex)\r\n"))
        XCTAssertNil(SdpAudioPolicy.extractDtlsFingerprint(from: "v=0\r\na=fingerprint:sha-1 AA:BB:CC:DD\r\n"))

        // Prefer sha-256 when multiple DTLS fingerprints appear in SDP
        let sha256Sample = Array(repeating: "12", count: 32).joined(separator: ":")
        let multiFpSdp = "v=0\r\na=fingerprint:sha-384 \(sha384Hex)\r\na=fingerprint:sha-256 \(sha256Sample)\r\n"
        XCTAssertEqual(SdpAudioPolicy.extractDtlsFingerprint(from: multiFpSdp), "sha-256 \(sha256Sample)")
        XCTAssertEqual(SdpAudioPolicy.normalizedDtlsFingerprint(from: multiFpSdp), sha256Sample)

        // Symmetric 4-byte call DTLS SAS golden vectors (byte-for-byte Android parity, both orders)
        for entry in try XCTUnwrap(sdpSection["symmetric_sas_cases"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let fpA = try XCTUnwrap(entry["fingerprint_a"] as? String)
            let fpB = try XCTUnwrap(entry["fingerprint_b"] as? String)
            let expected = try XCTUnwrap(entry["expected_symmetric_sas"] as? String)
            XCTAssertEqual(SdpAudioPolicy.symmetricPairSas(fpA, fpB), expected, "\(name) (A,B)")
            XCTAssertEqual(SdpAudioPolicy.symmetricPairSas(fpB, fpA), expected, "\(name) (B,A)")
            XCTAssertEqual(
                SdpAudioPolicy.resolveCallSasPrefix(localFingerprint: fpA, remoteFingerprint: fpB),
                expected,
                "\(name) resolveCallSasPrefix (A,B)"
            )
            XCTAssertEqual(
                SdpAudioPolicy.resolveCallSasPrefix(localFingerprint: fpB, remoteFingerprint: fpA),
                expected,
                "\(name) resolveCallSasPrefix (B,A)"
            )
            let sdpA = "v=0\r\na=fingerprint:sha-256 \(fpA)\r\n"
            let sdpB = "v=0\r\na=fingerprint:sha-256 \(fpB)\r\n"
            XCTAssertEqual(
                SdpAudioPolicy.symmetricPairSas(localSdp: sdpA, remoteSdp: sdpB),
                expected,
                "\(name) SDP (A,B)"
            )
            XCTAssertEqual(
                SdpAudioPolicy.symmetricPairSas(localSdp: sdpB, remoteSdp: sdpA),
                expected,
                "\(name) SDP (B,A)"
            )
            // Pre-answer single-fingerprint fallback (`remote ?? local`)
            let normA = try XCTUnwrap(SdpAudioPolicy.normalizeFingerprintValue(fpA))
            let normB = try XCTUnwrap(SdpAudioPolicy.normalizeFingerprintValue(fpB))
            XCTAssertEqual(
                SdpAudioPolicy.resolveCallSasPrefix(localFingerprint: fpA, remoteFingerprint: nil),
                normA.split(separator: ":").prefix(4).joined(separator: ":")
            )
            XCTAssertEqual(
                SdpAudioPolicy.resolveCallSasPrefix(localFingerprint: nil, remoteFingerprint: fpB),
                normB.split(separator: ":").prefix(4).joined(separator: ":")
            )
        }
    }

    // MARK: - 4. Timezone Hint, Learning Context, Voice Transcript, Smart Link Classifier & Friend Invite Link

    func testTimezoneLearningTranscriptSmartLinkAndInviteLinkVectors() throws {
        let root = try Self.loadVectors()
        let decoder = JSONDecoder()

        // Timezone hint
        let tzSection = try XCTUnwrap(root["timezone_hint"] as? [String: Any])
        for entry in try XCTUnwrap(tzSection["valid_hints"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let wire = try XCTUnwrap(entry["wire_json"] as? String)
            let hint = try decoder.decode(PeerTimezoneHint.self, from: Data(wire.utf8))
            XCTAssertEqual(hint.revision, (entry["expected_revision"] as? NSNumber)?.int64Value, name)
            XCTAssertEqual(hint.tz, entry["expected_tz"] as? String, name)
            XCTAssertEqual(!hint.isShared, try XCTUnwrap(entry["expected_is_cleared"] as? Bool), name)
        }
        for entry in try XCTUnwrap(tzSection["invalid_hints"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let wire = try XCTUnwrap(entry["wire_json"] as? String)
            XCTAssertThrowsError(try decoder.decode(PeerTimezoneHint.self, from: Data(wire.utf8)), name)
        }

        // Learning context
        let lcSection = try XCTUnwrap(root["learning_context"] as? [String: Any])
        for entry in try XCTUnwrap(lcSection["valid_contexts"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let wire = try XCTUnwrap(entry["wire_json"] as? String)
            let ctx = try decoder.decode(PeerLearningContext.self, from: Data(wire.utf8))
            XCTAssertEqual(ctx.revision, (entry["expected_revision"] as? NSNumber)?.int64Value, name)
            XCTAssertEqual(ctx.practice, entry["expected_practice"] as? String, name)
            XCTAssertEqual(ctx.known, entry["expected_known"] as? String, name)
            XCTAssertEqual(ctx.mode?.rawValue, entry["expected_mode"] as? String, name)
            XCTAssertEqual(!ctx.isShared, try XCTUnwrap(entry["expected_is_cleared"] as? Bool), name)
            let expectedAllowRecasts = (entry["expected_allow_gentle_recasts"] as? Bool) ?? false
            XCTAssertEqual(ctx.allowGentleRecasts, expectedAllowRecasts, name)
        }
        for entry in try XCTUnwrap(lcSection["invalid_contexts"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let wire = try XCTUnwrap(entry["wire_json"] as? String)
            XCTAssertThrowsError(try decoder.decode(PeerLearningContext.self, from: Data(wire.utf8)), name)
        }

        // Voice transcript metadata (valid + strict decode bounds)
        let vtSection = try XCTUnwrap(root["voice_transcript_metadata"] as? [String: Any])
        for entry in try XCTUnwrap(vtSection["valid_records"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let wire = try XCTUnwrap(entry["wire_json"] as? String)
            let meta = try decoder.decode(VoiceTranscriptMetadata.self, from: Data(wire.utf8))
            XCTAssertEqual(meta.isTruncated, try XCTUnwrap(entry["expected_is_truncated"] as? Bool), name)
            XCTAssertEqual(meta.segments.count, try XCTUnwrap(entry["expected_segment_count"] as? Int), name)
            XCTAssertEqual(meta.fullText, try XCTUnwrap(entry["expected_full_text"] as? String), name)
        }
        let invalidTranscripts = [
            #"{"schema":2,"engine":"e","language_code":"en","locale_identifier":"en-US","audio_duration_ms":1000,"full_text":"hi","generated_at_epoch_ms":1,"segments":[]}"#,
            #"{"schema":1,"engine":"   ","language_code":"en","locale_identifier":"en-US","audio_duration_ms":1000,"full_text":"hi","generated_at_epoch_ms":1,"segments":[]}"#,
            #"{"schema":1,"engine":"e","language_code":"en","locale_identifier":"en-US","audio_duration_ms":999999,"full_text":"hi","generated_at_epoch_ms":1,"segments":[]}"#,
            #"{"schema":1,"engine":"e","language_code":"en","locale_identifier":"en-US","audio_duration_ms":1000,"full_text":"hi","generated_at_epoch_ms":1,"segments":[{"index":0,"text":"hi","start_ms":0,"duration_ms":500,"confidence":1.5}]}"#,
            #"{"schema":1,"engine":"e","language_code":"en","locale_identifier":"en-US","audio_duration_ms":1000,"full_text":"hi","generated_at_epoch_ms":1,"segments":[{"index":0,"text":"hi","start_ms":0,"duration_ms":500,"confidence":-0.1}]}"#
        ]
        for bad in invalidTranscripts {
            XCTAssertThrowsError(try decoder.decode(VoiceTranscriptMetadata.self, from: Data(bad.utf8)))
        }

        // Smart link classifier
        let slSection = try XCTUnwrap(root["smart_link_classifier"] as? [String: Any])
        for entry in try XCTUnwrap(slSection["valid_urls"] as? [[String: Any]]) {
            let url = try XCTUnwrap(entry["url"] as? String)
            let classified = try XCTUnwrap(SmartLinkClassifier.classify(url: url), url)
            XCTAssertEqual(classified.bucket.rawValue, try XCTUnwrap(entry["expected_bucket"] as? String), url)
            XCTAssertEqual(classified.serviceLabel, try XCTUnwrap(entry["expected_service_label"] as? String), url)
            XCTAssertEqual(classified.subtype, entry["expected_subtype"] as? String, url)
        }
        for rejected in try XCTUnwrap(slSection["rejected_urls"] as? [String]) {
            XCTAssertNil(SmartLinkClassifier.classify(url: rejected), "Expected rejected URL: \(rejected)")
        }

        // Friend invitation link
        let invSection = try XCTUnwrap(root["friend_invitation_link"] as? [String: Any])
        for entry in try XCTUnwrap(invSection["valid_links"] as? [[String: Any]]) {
            let raw = try XCTUnwrap(entry["url"] as? String)
            let expected = try XCTUnwrap(entry["expected_username"] as? String)
            let url = try XCTUnwrap(URL(string: raw))
            XCTAssertEqual(FriendInvitationLink.username(in: url), expected, raw)
        }
        for rejected in try XCTUnwrap(invSection["rejected_links"] as? [String]) {
            if let url = URL(string: rejected) {
                XCTAssertNil(FriendInvitationLink.username(in: url), "Expected rejected invite: \(rejected)")
            }
        }
    }
}
