import Foundation
import VipiCore
import XCTest

/// Verifies every cross-platform golden vector in `qa/protocol/etiquette-group-vectors-v1.json`
/// (shared with Android `:core:test` and `vipi-backend` commit `6dd65a6c`).
final class GroupEtiquetteVectorTests: XCTestCase {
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
            .appendingPathComponent("etiquette-group-vectors-v1.json")
        let data = try Data(contentsOf: fixtureURL)
        return try XCTUnwrap(
            JSONSerialization.jsonObject(with: data) as? [String: Any],
            "Expected top-level JSON object in \(fixtureURL.path)"
        )
    }

    private static func int64Value(_ raw: Any?) -> Int64? {
        if let num = raw as? NSNumber, type(of: num) != type(of: NSNumber(value: true)) {
            return num.int64Value
        }
        return nil
    }

    private static func intValue(_ raw: Any?) -> Int? {
        int64Value(raw).map(Int.init)
    }

    private static func parseSchedule(_ raw: [String: Any]) throws -> LocalRoutineSchedule {
        let rawBlocks = try XCTUnwrap(raw["blocks"] as? [[String: Any]])
        let blocks = try rawBlocks.map { b -> LocalRoutineBlock in
            let kind: RoutineWindowKind? =
                (b["kind"] as? String).flatMap { RoutineWindowKind(rawValue: $0) }
            return LocalRoutineBlock(
                id: try XCTUnwrap(b["id"] as? String),
                kind: kind,
                zone: try XCTUnwrap(VipiTownZone(rawValue: try XCTUnwrap(b["zone"] as? String))),
                vibe: try XCTUnwrap(VipiTownVibe(rawValue: try XCTUnwrap(b["vibe"] as? String))),
                days: try XCTUnwrap(intValue(b["days"])),
                startMin: try XCTUnwrap(intValue(b["start_min"])),
                endMin: try XCTUnwrap(intValue(b["end_min"]))
            )
        }
        return LocalRoutineSchedule(
            tz: try XCTUnwrap(raw["tz"] as? String),
            blocks: blocks,
            shareRoutineHint: try XCTUnwrap(raw["share_routine_hint"] as? Bool),
            serverQuietWindowEnabled: try XCTUnwrap(raw["server_quiet_window_enabled"] as? Bool)
        )
    }

    private static func parseEtiquette(_ raw: Any?) throws -> EtiquettePayload? {
        guard let dict = raw as? [String: Any] else { return nil }
        let mode = try XCTUnwrap(EtiquetteMode(rawValue: try XCTUnwrap(dict["mode"] as? String)))
        let bucket = (dict["bucket"] as? String).flatMap { EtiquetteBucket(rawValue: $0) }
        return EtiquettePayload(
            mode: mode,
            bucket: bucket,
            deliverAlertAtMs: int64Value(dict["deliver_alert_at_ms"]),
            targetTz: dict["target_tz"] as? String,
            burstGroupId: dict["burst_group_id"] as? String,
            burstHoldSec: intValue(dict["burst_hold_sec"])
        )
    }

    private static func parseRoutineHint(_ raw: Any?) throws -> PeerRoutineHint? {
        guard let dict = raw as? [String: Any] else { return nil }
        let jsonData = try JSONSerialization.data(withJSONObject: dict)
        let jsonString = try XCTUnwrap(String(data: jsonData, encoding: .utf8))
        return PeerRoutineHint.parseWire(jsonString, trust: EtiquetteTrustContext(isTrusted: true))
    }

    func testConstantsAndGroupEtiquettePreferencesMatchGoldenVectors() throws {
        let root = try Self.loadVectors()
        XCTAssertEqual(Self.int64Value(root["schema_version"]), 1)
        let c = try XCTUnwrap(root["constants"] as? [String: Any])
        XCTAssertEqual(Self.intValue(c["burst_hold_min_sec"]), EtiquettePayload.minBurstHoldSec)
        XCTAssertEqual(Self.intValue(c["burst_hold_max_sec"]), EtiquettePayload.maxBurstHoldSec)
        XCTAssertEqual(Self.intValue(c["burst_hold_default_sec"]), EtiquettePayload.defaultBurstHoldSec)
        XCTAssertEqual(Self.int64Value(c["burst_hold_max_cap_ms"]), EtiquettePayload.maxBurstCapMs)
        let rawPresets = try XCTUnwrap(c["preset_burst_hold_seconds"] as? [Any])
        XCTAssertEqual(rawPresets.compactMap { Self.intValue($0) }, GroupEtiquettePreference.presetBurstHoldSeconds)
        XCTAssertEqual(Self.intValue(c["max_member_overrides"]), GroupEtiquettePlanner.maxMemberOverrides)

        let prefCases = try XCTUnwrap(root["group_etiquette_preference_cases"] as? [[String: Any]])
        XCTAssertEqual(prefCases.count, 7)
        for tc in prefCases {
            let name = try XCTUnwrap(tc["name"] as? String)
            let mode = GroupEtiquettePreferenceMode.fromWire(tc["mode_raw"] as? String)
            let pref = GroupEtiquettePreference(
                mode: mode, burstHoldSeconds: Self.intValue(tc["burst_hold_seconds"])
            )
            XCTAssertEqual(pref.mode.rawValue, try XCTUnwrap(tc["expected_mode"] as? String), name)
            XCTAssertEqual(
                pref.effectiveBurstHoldSeconds, Self.intValue(tc["expected_effective_hold_sec"]), name
            )
            XCTAssertEqual(pref.isValidWire, try XCTUnwrap(tc["expected_valid_wire"] as? Bool), name)
            XCTAssertEqual(
                pref.canonicalJSONString, try XCTUnwrap(tc["expected_canonical_json"] as? String), name
            )
        }
    }

    func testHoldBurstWireBoundsAndCoalescerScenariosMatchGoldenVectors() throws {
        let root = try Self.loadVectors()
        let wireCases = try XCTUnwrap(root["hold_burst_wire_bounds_cases"] as? [[String: Any]])
        XCTAssertEqual(wireCases.count, 8)
        for tc in wireCases {
            let name = try XCTUnwrap(tc["name"] as? String)
            let decoded = EtiquettePayload.decodeWire(
                json: try XCTUnwrap(tc["wire_json"] as? String),
                createdAtMs: 1_768_478_400_000,
                transportSilent: false
            )
            XCTAssertEqual(decoded.payload != nil, try XCTUnwrap(tc["expected_valid"] as? Bool), name)
            XCTAssertEqual(decoded.payload?.burstHoldSec, Self.intValue(tc["expected_hold_sec"]), name)
        }

        let scenarios = try XCTUnwrap(root["hold_burst_coalescer_scenarios"] as? [[String: Any]])
        XCTAssertEqual(scenarios.count, 3)
        for sc in scenarios {
            let name = try XCTUnwrap(sc["name"] as? String)
            let schedule: LocalRoutineSchedule?
            if let rawSched = sc["receiver_schedule"] as? [String: Any] {
                schedule = try Self.parseSchedule(rawSched)
            } else {
                schedule = nil
            }
            var window: HoldBurstWindowState?
            let steps = try XCTUnwrap(sc["steps"] as? [[String: Any]])
            for (idx, step) in steps.enumerated() {
                let label = "\(name)#\(idx)"
                let res = HoldBurstCoalescer.scheduleOrCoalesce(
                    existing: window,
                    messageId: try XCTUnwrap(step["message_id"] as? String),
                    nowMs: try XCTUnwrap(Self.int64Value(step["now_ms"])),
                    requestedHoldSec: Self.intValue(step["requested_hold_sec"]),
                    receiverSchedule: schedule
                )
                XCTAssertEqual(
                    res.releaseAtMs, try XCTUnwrap(Self.int64Value(step["expected_release_at_ms"])), label
                )
                XCTAssertEqual(res.coalesced, try XCTUnwrap(step["expected_coalesced"] as? Bool), label)
                XCTAssertEqual(res.cappedAtCeiling, try XCTUnwrap(step["expected_capped"] as? Bool), label)
                XCTAssertEqual(
                    res.overriddenByQuietWindow,
                    try XCTUnwrap(step["expected_overridden_quiet"] as? Bool),
                    label
                )
                XCTAssertEqual(
                    res.burstCount, try XCTUnwrap(Self.intValue(step["expected_burst_count"])), label
                )
                XCTAssertEqual(
                    res.state != nil, try XCTUnwrap(step["expected_has_open_state"] as? Bool), label
                )
                window = res.state
            }
        }
    }

    func testDirectAndGroupBroadcastWirePlansAndNegativeValidationMatchGoldenVectors() throws {
        let root = try Self.loadVectors()
        let directCases = try XCTUnwrap(root["direct_etiquette_wire_plan_cases"] as? [[String: Any]])
        XCTAssertEqual(directCases.count, 4)
        for tc in directCases {
            let name = try XCTUnwrap(tc["name"] as? String)
            let plan = DirectEtiquetteWirePlanner.planDirect(
                etiquette: try Self.parseEtiquette(tc["etiquette"]),
                createdAtMs: try XCTUnwrap(Self.int64Value(tc["created_at_ms"])),
                resolvedDeliverAtMs: Self.int64Value(tc["resolved_deliver_at_ms"]),
                transportSilent: try XCTUnwrap(tc["transport_silent"] as? Bool),
                isNonTimelineControl: try XCTUnwrap(tc["is_non_timeline_control"] as? Bool),
                urgency: tc["urgency"] as? String
            )
            XCTAssertEqual(plan.silent, try XCTUnwrap(tc["expected_silent"] as? Bool), name)
            XCTAssertEqual(plan.deliveryMode?.rawValue, tc["expected_delivery_mode"] as? String, name)
            XCTAssertEqual(plan.wakeBucketAtMs, Self.int64Value(tc["expected_wake_bucket_at_ms"]), name)
            XCTAssertEqual(plan.burstHoldSeconds, Self.intValue(tc["expected_burst_hold_seconds"]), name)
        }

        let groupCases = try XCTUnwrap(root["group_broadcast_plan_cases"] as? [[String: Any]])
        XCTAssertEqual(groupCases.count, 4)
        for tc in groupCases {
            let name = try XCTUnwrap(tc["name"] as? String)
            let rawMembers = try XCTUnwrap(tc["members"] as? [[String: Any]])
            let members = try rawMembers.map { m -> GroupBroadcastMemberEtiquetteInput in
                GroupBroadcastMemberEtiquetteInput(
                    memberId: try XCTUnwrap(m["member_id"] as? String),
                    tz: m["tz"] as? String,
                    routineHint: try Self.parseRoutineHint(m["routine_hint"]),
                    explicitMode: (m["explicit_mode"] as? String).flatMap { WireDeliveryMode.fromWire($0) },
                    explicitBurstHoldSec: Self.intValue(m["explicit_burst_hold_sec"])
                )
            }
            let plan = GroupEtiquettePlanner.planBroadcast(
                etiquette: try Self.parseEtiquette(tc["etiquette"]),
                createdAtMs: try XCTUnwrap(Self.int64Value(tc["created_at_ms"])),
                senderTz: try XCTUnwrap(tc["sender_tz"] as? String),
                members: members,
                transportSilent: try XCTUnwrap(tc["transport_silent"] as? Bool),
                isControl: try XCTUnwrap(tc["is_control"] as? Bool)
            )
            XCTAssertEqual(
                plan.isValidForBackend(), try XCTUnwrap(tc["expected_valid_for_backend"] as? Bool), name
            )
            XCTAssertEqual(
                plan.canonicalWireJSONString,
                try XCTUnwrap(tc["expected_canonical_wire_json"] as? String),
                name
            )
        }

        let negCases = try XCTUnwrap(root["broadcast_validation_negative_cases"] as? [[String: Any]])
        XCTAssertEqual(negCases.count, 8)
        for tc in negCases {
            let name = try XCTUnwrap(tc["name"] as? String)
            let rawWakes = try XCTUnwrap(tc["member_wake_buckets_ms"] as? [String: Any])
            let memberWakes = try rawWakes.mapValues { try XCTUnwrap(Self.int64Value($0)) }
            let rawModes = try XCTUnwrap(tc["member_delivery_modes"] as? [String: Any])
            let memberModes = try rawModes.mapValues { rawVal -> WireDeliveryMode in
                try XCTUnwrap(WireDeliveryMode.fromWire(try XCTUnwrap(rawVal as? String)))
            }
            let rawHolds = try XCTUnwrap(tc["member_burst_hold_seconds"] as? [String: Any])
            let memberHolds = try rawHolds.mapValues { try XCTUnwrap(Self.intValue($0)) }
            let plan = GroupBroadcastEtiquetteWirePlan(
                isControl: try XCTUnwrap(tc["is_control"] as? Bool),
                silent: try XCTUnwrap(tc["silent"] as? Bool),
                deliveryMode: (tc["delivery_mode"] as? String).flatMap { WireDeliveryMode.fromWire($0) },
                wakeBucketAtMs: Self.int64Value(tc["wake_bucket_at_ms"]),
                burstHoldSeconds: Self.intValue(tc["burst_hold_seconds"]),
                memberWakeBucketsMs: memberWakes,
                memberDeliveryModes: memberModes,
                memberBurstHoldSeconds: memberHolds
            )
            XCTAssertEqual(plan.isValidForBackend(), try XCTUnwrap(tc["expected_valid"] as? Bool), name)
        }
    }

    func testGroupReceiverWakeDeferralPhase4PolicyAndPushMetadataMatchGoldenVectors() throws {
        let root = try Self.loadVectors()
        let wakeCases = try XCTUnwrap(root["group_receiver_wake_deferral_cases"] as? [[String: Any]])
        XCTAssertEqual(wakeCases.count, 9)
        for tc in wakeCases {
            let name = try XCTUnwrap(tc["name"] as? String)
            let verdict = GroupEtiquettePlanner.resolveReceiverWakeDeferral(
                pushLevel: try XCTUnwrap(GroupPushLevel(rawValue: try XCTUnwrap(tc["push_level"] as? String))),
                isMentioned: try XCTUnwrap(tc["is_mentioned"] as? Bool),
                senderDefaultMode: (tc["sender_default_mode"] as? String).flatMap { WireDeliveryMode.fromWire($0) },
                senderMemberMode: (tc["sender_member_mode"] as? String).flatMap { WireDeliveryMode.fromWire($0) },
                senderDefaultWakeBucketMs: Self.int64Value(tc["sender_default_wake_bucket_ms"]),
                senderMemberWakeBucketMs: Self.int64Value(tc["sender_member_wake_bucket_ms"]),
                senderBurstHoldSeconds: Self.intValue(tc["sender_burst_hold_seconds"]),
                cursorPreference: GroupEtiquettePreference.fromWire(
                    modeRaw: tc["cursor_mode"] as? String,
                    burstHoldSeconds: Self.intValue(tc["cursor_burst_hold_seconds"])
                ),
                devicePreference: GroupEtiquettePreference.fromWire(
                    modeRaw: tc["device_mode"] as? String,
                    burstHoldSeconds: Self.intValue(tc["device_burst_hold_seconds"])
                ),
                nowMs: try XCTUnwrap(Self.int64Value(tc["now_ms"])),
                activeQuietWindowEndMs: Self.int64Value(tc["active_quiet_window_end_ms"])
            )
            XCTAssertEqual(verdict.route.rawValue, try XCTUnwrap(tc["expected_route"] as? String), name)
            XCTAssertEqual(verdict.wakeBucketAtMs, Self.int64Value(tc["expected_wake_bucket_at_ms"]), name)
            XCTAssertEqual(verdict.burstHoldSeconds, Self.intValue(tc["expected_burst_hold_seconds"]), name)
            XCTAssertEqual(verdict.reason, try XCTUnwrap(tc["expected_reason"] as? String), name)
        }

        let policyCases = try XCTUnwrap(root["etiquette_policy_phase4_cases"] as? [[String: Any]])
        XCTAssertEqual(policyCases.count, 5)
        for tc in policyCases {
            let name = try XCTUnwrap(tc["name"] as? String)
            let schedule: LocalRoutineSchedule?
            if let rawSched = tc["receiver_schedule"] as? [String: Any] {
                schedule = try Self.parseSchedule(rawSched)
            } else {
                schedule = nil
            }
            let decision = EtiquettePolicy.resolve(
                EtiquettePolicyInput(
                    nowMs: try XCTUnwrap(Self.int64Value(tc["now_ms"])),
                    createdAtMs: try XCTUnwrap(Self.int64Value(tc["created_at_ms"])),
                    contactOverride: ContactEtiquetteOverride.fromWire(tc["contact_override"] as? String),
                    receiverSchedule: schedule,
                    senderMode: try XCTUnwrap(EtiquetteMode(rawValue: try XCTUnwrap(tc["sender_mode"] as? String))),
                    senderBurstHoldSec: Self.intValue(tc["sender_burst_hold_sec"]),
                    existingBurstStartedAtMs: Self.int64Value(tc["existing_burst_started_at_ms"]),
                    existingBurstFireAtMs: Self.int64Value(tc["existing_burst_fire_at_ms"]),
                    existingBurstCapAtMs: Self.int64Value(tc["existing_burst_cap_at_ms"]),
                    receiverEtiquetteMode: GroupEtiquettePreferenceMode.fromWire(
                        tc["receiver_etiquette_mode"] as? String
                    ),
                    receiverBurstHoldSec: Self.intValue(tc["receiver_burst_hold_sec"])
                )
            )
            XCTAssertEqual(decision.action.rawValue, try XCTUnwrap(tc["expected_action"] as? String), name)
            XCTAssertEqual(decision.reason, try XCTUnwrap(tc["expected_reason"] as? String), name)
            XCTAssertEqual(decision.deliverAlertAtMs, Self.int64Value(tc["expected_deliver_at_ms"]), name)
            XCTAssertEqual(
                decision.senderSeesHoldStatus,
                try XCTUnwrap(tc["expected_sender_sees_hold_status"] as? Bool),
                name
            )
        }

        let pushCases = try XCTUnwrap(root["push_wake_metadata_cases"] as? [[String: Any]])
        XCTAssertEqual(pushCases.count, 5)
        for tc in pushCases {
            let name = try XCTUnwrap(tc["name"] as? String)
            let rawFields = try XCTUnwrap(tc["fields"] as? [String: String])
            let parsed = PushWakeNotificationMetadata.parse(stringFields: rawFields)
            XCTAssertEqual(
                parsed.isInboxChanged, try XCTUnwrap(tc["expected_is_inbox_changed"] as? Bool), name
            )
            XCTAssertEqual(parsed.isWakeV1, try XCTUnwrap(tc["expected_is_wake_v1"] as? Bool), name)
            XCTAssertEqual(parsed.burstCount, Self.intValue(tc["expected_burst_count"]), name)
            XCTAssertEqual(
                parsed.isHoldBurstWake, try XCTUnwrap(tc["expected_is_hold_burst_wake"] as? Bool), name
            )
        }

        // APNs integer/NSNumber burst_count parity (backend APNs sends Int rather than String)
        let apnsMeta = PushWakeNotificationMetadata.parse(userInfo: [
            "kind": "inbox_changed",
            "wake": "wake-v1",
            "burst_count": 3
        ])
        XCTAssertTrue(apnsMeta.isInboxChanged)
        XCTAssertTrue(apnsMeta.isWakeV1)
        XCTAssertEqual(apnsMeta.burstCount, 3)
        XCTAssertTrue(apnsMeta.isHoldBurstWake)
        XCTAssertEqual(
            PushWakeNotificationMetadata.parse(userInfo: [
                "kind": "inbox_changed", "wake": "wake-v1", "burst_count": NSNumber(value: 1)
            ]).burstCount,
            1
        )
        XCTAssertNil(
            PushWakeNotificationMetadata.parse(userInfo: [
                "kind": "inbox_changed", "wake": "wake-v1", "burst_count": NSNumber(value: true)
            ]).burstCount
        )
        XCTAssertNil(
            PushWakeNotificationMetadata.parse(userInfo: [
                "kind": "inbox_changed", "wake": "wake-v1", "burst_count": true
            ]).burstCount
        )

        // Anti-pull-forward replay guard retains larger burstHoldSec
        let existingBurst = EtiquettePayload(
            mode: .holdBurst,
            burstGroupId: "550e8400-e29b-41d4-a716-446655440009",
            burstHoldSec: 150
        )
        let replayedBurst = EtiquettePayload(
            mode: .holdBurst,
            burstGroupId: "550e8400-e29b-41d4-a716-446655440009",
            burstHoldSec: 90
        )
        let reconciled = EtiquetteMutationGuard.reconcileIncomingReplay(
            existing: existingBurst, replayed: replayedBurst
        )
        XCTAssertEqual(reconciled.mode, .holdBurst)
        XCTAssertEqual(reconciled.burstHoldSec, 150)
        XCTAssertNotNil(reconciled.burstGroupId)
        XCTAssertNil(GroupEtiquettePreferenceMode.fromWireStrict("unknown_mode"))
        XCTAssertFalse(WireDeliveryMode.control.isAllowedForGroupMember)
        XCTAssertTrue(WireDeliveryMode.holdBurst.isAllowedForGroupMember)
    }

    func testDirectCallOfferUrgencyNeverEmitsSilentConflict() {
        let offerPlan = DirectEtiquetteWirePlanner.planDirect(
            etiquette: nil,
            createdAtMs: 1_768_478_400_000,
            resolvedDeliverAtMs: nil,
            transportSilent: false,
            isNonTimelineControl: true,
            urgency: "call"
        )
        XCTAssertFalse(offerPlan.silent)
        XCTAssertNil(offerPlan.deliveryMode)
        XCTAssertNil(offerPlan.wakeBucketAtMs)
        XCTAssertNil(offerPlan.burstHoldSeconds)

        let offerForcedNonSilent = DirectEtiquetteWirePlanner.planDirect(
            etiquette: nil,
            createdAtMs: 1_768_478_400_000,
            resolvedDeliverAtMs: nil,
            transportSilent: true,
            isNonTimelineControl: true,
            urgency: "call"
        )
        XCTAssertFalse(offerForcedNonSilent.silent)

        let cancelPlan = DirectEtiquetteWirePlanner.planDirect(
            etiquette: nil,
            createdAtMs: 1_768_478_400_000,
            resolvedDeliverAtMs: nil,
            transportSilent: true,
            isNonTimelineControl: true,
            urgency: "call_cancel"
        )
        XCTAssertTrue(cancelPlan.silent)
        XCTAssertNil(cancelPlan.deliveryMode)
    }
}
