import Foundation
import VipiCore
import XCTest

/// Verifies every cross-platform golden vector in `qa/protocol/etiquette-vectors-v1.json`
/// (shared with Android `:core:test`) against VipiCore Etiquette & LocalRoutine engines.
final class EtiquetteVectorTests: XCTestCase {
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
            .appendingPathComponent("etiquette-vectors-v1.json")
        let data = try Data(contentsOf: fixtureURL)
        return try XCTUnwrap(
            JSONSerialization.jsonObject(with: data) as? [String: Any],
            "Expected top-level JSON object in \(fixtureURL.path)"
        )
    }

    private static func int64Value(_ raw: Any?) -> Int64? {
        if let num = raw as? NSNumber {
            return num.int64Value
        }
        return nil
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

    private static func parseSchedule(_ raw: [String: Any]) throws -> LocalRoutineSchedule {
        let exception: LocalRoutineException?
        if let ex = raw["exception"] as? [String: Any] {
            let kind = try XCTUnwrap(LocalRoutineExceptionKind(rawValue: try XCTUnwrap(ex["kind"] as? String)))
            let zone = try XCTUnwrap(VipiTownZone(rawValue: try XCTUnwrap(ex["zone"] as? String)))
            let vibe = try XCTUnwrap(VipiTownVibe(rawValue: try XCTUnwrap(ex["vibe"] as? String)))
            let expiresAt = try XCTUnwrap(int64Value(ex["expires_at_ms"]))
            exception = LocalRoutineException(kind: kind, zone: zone, vibe: vibe, expiresAtMs: expiresAt)
        } else {
            exception = nil
        }

        let rawBlocks = try XCTUnwrap(raw["blocks"] as? [[String: Any]])
        let blocks = try rawBlocks.map { b -> LocalRoutineBlock in
            let kind: RoutineWindowKind?
            if let kStr = b["kind"] as? String {
                kind = try XCTUnwrap(RoutineWindowKind(rawValue: kStr))
            } else {
                kind = nil
            }
            return LocalRoutineBlock(
                id: try XCTUnwrap(b["id"] as? String),
                kind: kind,
                zone: try XCTUnwrap(VipiTownZone(rawValue: try XCTUnwrap(b["zone"] as? String))),
                vibe: try XCTUnwrap(VipiTownVibe(rawValue: try XCTUnwrap(b["vibe"] as? String))),
                days: Int(try XCTUnwrap(int64Value(b["days"]))),
                startMin: Int(try XCTUnwrap(int64Value(b["start_min"]))),
                endMin: Int(try XCTUnwrap(int64Value(b["end_min"])))
            )
        }

        return LocalRoutineSchedule(
            tz: try XCTUnwrap(raw["tz"] as? String),
            blocks: blocks,
            shareRoutineHint: try XCTUnwrap(raw["share_routine_hint"] as? Bool),
            serverQuietWindowEnabled: try XCTUnwrap(raw["server_quiet_window_enabled"] as? Bool),
            exception: exception
        )
    }

    private static func parseTrust(_ raw: [String: Any]) throws -> EtiquetteTrustContext {
        EtiquetteTrustContext(
            isTrusted: try XCTUnwrap(raw["is_trusted"] as? Bool),
            isBlocked: try XCTUnwrap(raw["is_blocked"] as? Bool),
            isGuest: try XCTUnwrap(raw["is_guest"] as? Bool),
            hasUnreviewedIdentityChange: try XCTUnwrap(raw["has_unreviewed_identity_change"] as? Bool)
        )
    }

    private static func parseRoutineHintDict(_ raw: Any?) throws -> PeerRoutineHint? {
        guard let dict = raw as? [String: Any] else { return nil }
        let jsonData = try JSONSerialization.data(withJSONObject: dict)
        let jsonString = try XCTUnwrap(String(data: jsonData, encoding: .utf8))
        return PeerRoutineHint.parseWire(jsonString, trust: EtiquetteTrustContext(isTrusted: true))
    }

    func testProtocolConstantsAndBackupStrippingMatchGoldenVectors() throws {
        let root = try Self.loadVectors()
        XCTAssertEqual(Self.int64Value(root["schema_version"]), 1)
        let c = try XCTUnwrap(root["constants"] as? [String: Any])
        XCTAssertEqual(Self.int64Value(c["etiquette_version"]), Int64(EtiquettePayload.currentVersion))
        XCTAssertEqual(Self.int64Value(c["routine_hint_version"]), Int64(PeerRoutineHint.currentVersion))
        XCTAssertEqual(Self.int64Value(c["max_defer_horizon_ms"]), EtiquettePayload.maxDeferHorizonMs)
        XCTAssertEqual(Self.int64Value(c["min_custom_lead_ms"]), EtiquettePayload.minCustomLeadMs)
        XCTAssertEqual(Self.int64Value(c["routine_block_quantum_min"]), Int64(LocalRoutineEngine.routineQuantumMin))
        XCTAssertEqual(
            Self.int64Value(c["server_quiet_quantum_min"]),
            Int64(LocalRoutineEngine.serverQuietQuantumMin)
        )
        XCTAssertEqual(Self.int64Value(c["push_wake_bucket_ms"]), PushWakeScheduleMath.wakeBucketMs)
        XCTAssertEqual(Self.int64Value(c["max_routine_hint_windows"]), Int64(PeerRoutineHint.maxWindows))
        XCTAssertEqual(Self.int64Value(c["urgent_knock_cooldown_ms"]), EtiquettePolicy.urgentKnockCooldownMs)
        XCTAssertEqual(Self.int64Value(c["burst_hold_min_sec"]), Int64(EtiquettePayload.minBurstHoldSec))
        XCTAssertEqual(Self.int64Value(c["burst_hold_max_sec"]), Int64(EtiquettePayload.maxBurstHoldSec))
        XCTAssertEqual(
            Self.int64Value(c["required_chat_features_version_for_visible_message"]),
            Int64(EtiquettePayload.requiredChatFeaturesVersionValue)
        )

        let stripped = try XCTUnwrap(c["history_backup_stripped_vault_kinds"] as? [String])
        XCTAssertEqual(Set(stripped), DeferredThreadStateMachine.historyBackupStrippedVaultKinds)
        for kind in stripped {
            XCTAssertTrue(DeferredThreadStateMachine.shouldStripVaultKindFromBackup(kind))
        }
        XCTAssertFalse(DeferredThreadStateMachine.shouldStripVaultKindFromBackup("incoming"))
        XCTAssertFalse(DeferredThreadStateMachine.shouldStripVaultKindFromBackup("routine-local"))
    }

    func testPeerTimezoneWhisper14LocalesMatchGoldenVectors() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["peer_timezone_whisper_i18n_cases"] as? [[String: Any]])
        XCTAssertEqual(cases.count, 15)
        for entry in cases {
            let locale = try XCTUnwrap(entry["locale"] as? String)
            let clock = try XCTUnwrap(entry["clock"] as? String)
            let peerName = try XCTUnwrap(entry["peer_name"] as? String)
            let expected = try XCTUnwrap(entry["expected"] as? String)
            let actual = PeerLocalTimeSnapshot.formatWhisperLabel(
                formattedClock: clock,
                peerName: peerName,
                localeIdentifier: locale
            )
            XCTAssertEqual(actual, expected, "Mismatch for locale=\(locale)")
        }
    }

    func testLocalRoutineRoundingDstOvernightAndServerQuietWindowsMatchGoldenVectors() throws {
        let root = try Self.loadVectors()
        let lr = try XCTUnwrap(root["local_routine"] as? [String: Any])

        let roundingCases = try XCTUnwrap(lr["rounding_30m_cases"] as? [[String: Any]])
        XCTAssertEqual(roundingCases.count, 4)
        for entry in roundingCases {
            let rawStart = Int(try XCTUnwrap(Self.int64Value(entry["raw_start_min"])))
            let rawEnd = Int(try XCTUnwrap(Self.int64Value(entry["raw_end_min"])))
            let rounded = LocalRoutineEngine.roundWindowTo30Min(startMin: rawStart, endMin: rawEnd)
            if try XCTUnwrap(entry["kept"] as? Bool) {
                let unwrapped = try XCTUnwrap(rounded)
                XCTAssertEqual(unwrapped.0, Int(try XCTUnwrap(Self.int64Value(entry["expected_start_min"]))))
                XCTAssertEqual(unwrapped.1, Int(try XCTUnwrap(Self.int64Value(entry["expected_end_min"]))))
            } else {
                XCTAssertNil(rounded)
            }
        }

        let evalCases = try XCTUnwrap(lr["evaluation_cases"] as? [[String: Any]])
        XCTAssertEqual(evalCases.count, 10)
        for entry in evalCases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let schedule = try Self.parseSchedule(try XCTUnwrap(entry["schedule"] as? [String: Any]))
            let nowMs = try XCTUnwrap(Self.int64Value(entry["now_ms"]))
            let eval = LocalRoutineEngine.evaluate(schedule: schedule, nowMs: nowMs)
            XCTAssertEqual(eval.isAlertHolding, try XCTUnwrap(entry["expected_is_alert_holding"] as? Bool), name)
            XCTAssertEqual(eval.activeKind?.rawValue, entry["expected_active_kind"] as? String, name)
            XCTAssertEqual(eval.zone.rawValue, try XCTUnwrap(entry["expected_zone"] as? String), name)
            XCTAssertEqual(eval.vibe.rawValue, try XCTUnwrap(entry["expected_vibe"] as? String), name)
            XCTAssertEqual(eval.holdEndsAtMs, Self.int64Value(entry["expected_hold_ends_at_ms"]), name)
        }

        let travelCases = try XCTUnwrap(lr["timezone_travel_and_server_quiet_cases"] as? [[String: Any]])
        XCTAssertEqual(travelCases.count, 5)
        for entry in travelCases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let res = LocalRoutineEngine.applyTimezoneTravel(
                schedule: try Self.parseSchedule(try XCTUnwrap(entry["schedule"] as? [String: Any])),
                newTz: try XCTUnwrap(entry["new_tz"] as? String),
                nowMs: try XCTUnwrap(Self.int64Value(entry["now_ms"])),
                previousRevision: try XCTUnwrap(Self.int64Value(entry["previous_revision"]))
            )
            XCTAssertEqual(res.updatedSchedule.tz, try XCTUnwrap(entry["expected_tz"] as? String), name)
            XCTAssertEqual(res.tzChanged, try XCTUnwrap(entry["expected_tz_changed"] as? Bool), name)
            XCTAssertEqual(res.revision, try XCTUnwrap(Self.int64Value(entry["expected_revision"])), name)
            XCTAssertEqual(
                res.serverQuietWindow.enabled,
                try XCTUnwrap(entry["expected_server_quiet_enabled"] as? Bool),
                name
            )
            let rawExpectedBlocks = try XCTUnwrap(entry["expected_utc_blocks"] as? [[String: Any]])
            let expectedBlocks = try rawExpectedBlocks.map { b in
                ServerQuietUtcBlock(
                    startUtcMin: Int(try XCTUnwrap(Self.int64Value(b["start_utc_min"]))),
                    endUtcMin: Int(try XCTUnwrap(Self.int64Value(b["end_utc_min"])))
                )
            }
            XCTAssertEqual(res.serverQuietWindow.blocksUtc, expectedBlocks, name)
        }
    }

    func testRoutineHintPrivacyInboundValidationAndRevisionMonotonicityMatchGoldenVectors() throws {
        let root = try Self.loadVectors()
        let rh = try XCTUnwrap(root["routine_hint_cases"] as? [String: Any])

        for entry in try XCTUnwrap(rh["outbound_derivation_cases"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let hint = LocalRoutineEngine.deriveRoutineHint(
                schedule: try Self.parseSchedule(try XCTUnwrap(entry["schedule"] as? [String: Any])),
                revision: try XCTUnwrap(Self.int64Value(entry["revision"])),
                trust: try Self.parseTrust(try XCTUnwrap(entry["trust"] as? [String: Any]))
            )
            if try XCTUnwrap(entry["expected_emitted"] as? Bool) {
                let unwrapped = try XCTUnwrap(hint, name)
                XCTAssertEqual(
                    unwrapped.canonicalJSONString,
                    try XCTUnwrap(entry["expected_canonical_json"] as? String),
                    name
                )
            } else {
                XCTAssertNil(hint, name)
            }
        }

        for entry in try XCTUnwrap(rh["inbound_wire_validation_cases"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let parsed = PeerRoutineHint.parseWire(
                try XCTUnwrap(entry["wire_json"] as? String),
                trust: try Self.parseTrust(try XCTUnwrap(entry["trust"] as? [String: Any]))
            )
            if try XCTUnwrap(entry["expected_valid"] as? Bool) {
                let unwrapped = try XCTUnwrap(parsed, name)
                XCTAssertEqual(unwrapped.enabled, entry["expected_enabled"] as? Bool, name)
                XCTAssertEqual(
                    unwrapped.windows.count,
                    Self.int64Value(entry["expected_window_count"]).map(Int.init),
                    name
                )
            } else {
                XCTAssertNil(parsed, name)
            }
        }

        for entry in try XCTUnwrap(rh["revision_monotonicity_cases"] as? [[String: Any]]) {
            let stored = try XCTUnwrap(Self.int64Value(entry["stored_revision"]))
            let incoming = try XCTUnwrap(Self.int64Value(entry["incoming_revision"]))
            XCTAssertEqual(
                PeerRoutineHint.shouldAcceptRevision(storedRevision: stored, incomingRevision: incoming),
                try XCTUnwrap(entry["expected_accepted"] as? Bool)
            )
        }
    }

    func testEtiquetteWireSlotsComposerSheetGroupsV2PushWakesAndAntiPullForwardMatchGoldenVectors() throws {
        let root = try Self.loadVectors()
        let section = try XCTUnwrap(root["etiquette_wire_and_slots"] as? [String: Any])

        for entry in try XCTUnwrap(section["wire_cases"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let decoded = EtiquettePayload.decodeWire(
                json: try XCTUnwrap(entry["wire_json"] as? String),
                createdAtMs: try XCTUnwrap(Self.int64Value(entry["created_at_ms"])),
                transportSilent: try XCTUnwrap(entry["transport_silent"] as? Bool)
            )
            XCTAssertEqual(decoded.payload != nil, try XCTUnwrap(entry["expected_valid"] as? Bool), name)
            XCTAssertEqual(
                decoded.effectiveMode.rawValue,
                try XCTUnwrap(entry["expected_effective_mode"] as? String),
                name
            )
            XCTAssertEqual(
                decoded.payload?.deliverAlertAtMs,
                Self.int64Value(entry["expected_clamped_deliver_at_ms"]),
                name
            )
            if let payload = decoded.payload {
                XCTAssertEqual(
                    payload.requiredChatFeaturesVersion,
                    Int(try XCTUnwrap(Self.int64Value(entry["expected_required_chat_features_version"]))),
                    name
                )
            }
        }

        for entry in try XCTUnwrap(section["slot_resolution_cases"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let slot = EtiquetteSlotResolver.resolveBucket(
                bucket: try XCTUnwrap(EtiquetteBucket(rawValue: try XCTUnwrap(entry["bucket"] as? String))),
                nowMs: try XCTUnwrap(Self.int64Value(entry["now_ms"])),
                senderTz: try XCTUnwrap(entry["sender_tz"] as? String),
                peerRoutineHint: try Self.parseRoutineHintDict(entry["peer_routine_hint"]),
                peerTimezoneId: entry["peer_timezone_id"] as? String
            )
            XCTAssertEqual(
                slot.deliverAlertAtMs,
                try XCTUnwrap(Self.int64Value(entry["expected_deliver_at_ms"])),
                name
            )
            XCTAssertEqual(slot.targetTz, try XCTUnwrap(entry["expected_target_tz"] as? String), name)
        }

        for entry in try XCTUnwrap(section["custom_pick_time_cases"] as? [[String: Any]]) {
            let res = EtiquetteSlotResolver.validateCustomPickTime(
                nowMs: try XCTUnwrap(Self.int64Value(entry["now_ms"])),
                pickedMs: try XCTUnwrap(Self.int64Value(entry["picked_ms"]))
            )
            XCTAssertEqual(res.isValid, try XCTUnwrap(entry["expected_valid"] as? Bool))
            XCTAssertEqual(res.errorCode, entry["expected_error"] as? String)
        }

        for entry in try XCTUnwrap(section["composer_five_row_sheet_cases"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let rows = EtiquetteSlotResolver.buildComposerSheetRows(
                nowMs: try XCTUnwrap(Self.int64Value(entry["now_ms"])),
                senderTz: try XCTUnwrap(entry["sender_tz"] as? String),
                peerRoutineHint: try Self.parseRoutineHintDict(entry["peer_routine_hint"]),
                peerTimezoneId: entry["peer_timezone_id"] as? String
            )
            XCTAssertEqual(rows.count, 5, name)
            XCTAssertEqual(rows.map(\.kind.rawValue), try XCTUnwrap(entry["expected_row_kinds"] as? [String]), name)
            let rawExpectedTs = try XCTUnwrap(entry["expected_row_timestamps_ms"] as? [Any])
            let expectedTs = rawExpectedTs.map { Self.int64Value($0) }
            XCTAssertEqual(rows.map(\.deliverAlertAtMs), expectedTs, name)
        }

        for entry in try XCTUnwrap(section["push_wake_cases"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let secret = Self.hexToData(try XCTUnwrap(entry["secret_hex"] as? String))
            let deviceId = try XCTUnwrap(entry["device_id"] as? String)
            let createdAt = try XCTUnwrap(Self.int64Value(entry["created_at_ms"]))
            let targetMs = try XCTUnwrap(Self.int64Value(entry["target_ms"]))
            let spreadMs = try XCTUnwrap(Self.int64Value(entry["spread_ms"]))
            let bucket = PushWakeScheduleMath.quantizeTo30MinUtcBucket(targetMs: targetMs, createdAtMs: createdAt)
            let jitter = PushWakeScheduleMath.deterministicJitterMs(
                secret: secret,
                deviceId: deviceId,
                wakeBucketAtMs: bucket,
                spreadMs: spreadMs
            )
            let fireAt = PushWakeScheduleMath.computeFireAtMs(
                secret: secret,
                deviceId: deviceId,
                createdAtMs: createdAt,
                targetMs: targetMs,
                spreadMs: spreadMs
            )
            XCTAssertEqual(bucket, try XCTUnwrap(Self.int64Value(entry["expected_wake_bucket_at_ms"])), name)
            XCTAssertEqual(jitter, try XCTUnwrap(Self.int64Value(entry["expected_jitter_ms"])), name)
            XCTAssertEqual(fireAt, try XCTUnwrap(Self.int64Value(entry["expected_fire_at_ms"])), name)
        }

        for entry in try XCTUnwrap(section["groups_v2_member_resolution_cases"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let rawMembers = try XCTUnwrap(entry["members"] as? [[String: Any]])
            let members = try rawMembers.map { m in
                GroupEtiquetteMemberInput(
                    memberId: try XCTUnwrap(m["member_id"] as? String),
                    tz: try XCTUnwrap(m["tz"] as? String)
                )
            }
            let resolved = EtiquetteSlotResolver.resolveGroupV2Members(
                bucket: try XCTUnwrap(EtiquetteBucket(rawValue: try XCTUnwrap(entry["bucket"] as? String))),
                createdAtMs: try XCTUnwrap(Self.int64Value(entry["created_at_ms"])),
                members: members
            )
            let expDeliver = try XCTUnwrap(entry["expected_member_deliver_at_ms"] as? [String: Any])
            let expWake = try XCTUnwrap(entry["expected_member_wake_bucket_utc_ms"] as? [String: Any])
            for item in resolved {
                XCTAssertEqual(item.deliverAlertAtMs, Self.int64Value(expDeliver[item.memberId]), name)
                XCTAssertEqual(item.wakeBucketUtcMs, Self.int64Value(expWake[item.memberId]), name)
            }
        }

        for entry in try XCTUnwrap(section["anti_pull_forward_cases"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let original = EtiquettePayload(
                mode: try XCTUnwrap(EtiquetteMode(rawValue: try XCTUnwrap(entry["original_mode"] as? String))),
                deliverAlertAtMs: Self.int64Value(entry["original_deliver_at_ms"])
            )
            let attempted = EtiquettePayload(
                mode: try XCTUnwrap(EtiquetteMode(rawValue: try XCTUnwrap(entry["attempted_mode"] as? String))),
                deliverAlertAtMs: Self.int64Value(entry["attempted_deliver_at_ms"])
            )
            XCTAssertEqual(
                EtiquetteMutationGuard.isSenderPostSendEditAllowed(original: original, attempted: attempted),
                try XCTUnwrap(entry["expected_sender_edit_allowed"] as? Bool),
                name
            )
            let reconciled = EtiquetteMutationGuard.reconcileIncomingReplay(existing: original, replayed: attempted)
            XCTAssertEqual(reconciled.mode.rawValue, try XCTUnwrap(entry["expected_replay_mode"] as? String), name)
            XCTAssertEqual(
                reconciled.deliverAlertAtMs,
                Self.int64Value(entry["expected_replay_deliver_at_ms"]),
                name
            )
        }

        for entry in try XCTUnwrap(section["whisper_pill_cases"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let pill = EtiquetteSlotResolver.evaluateWhisperPill(
                nowMs: try XCTUnwrap(Self.int64Value(entry["now_ms"])),
                senderTz: try XCTUnwrap(entry["sender_tz"] as? String),
                peerName: try XCTUnwrap(entry["peer_name"] as? String),
                localeIdentifier: try XCTUnwrap(entry["locale"] as? String),
                peerRoutineHint: try Self.parseRoutineHintDict(entry["peer_routine_hint"]),
                peerTimezoneId: entry["peer_timezone_id"] as? String,
                trust: try Self.parseTrust(try XCTUnwrap(entry["trust"] as? [String: Any]))
            )
            XCTAssertEqual(pill.isVisible, try XCTUnwrap(entry["expected_visible"] as? Bool), name)
            XCTAssertEqual(pill.reason, entry["expected_reason"] as? String, name)
            XCTAssertEqual(pill.holdUntilMs, Self.int64Value(entry["expected_hold_until_ms"]), name)
        }
    }

    func testEtiquettePolicyPrecedenceMatrixMatchesAll19GoldenVectors() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["etiquette_policy_precedence_cases"] as? [[String: Any]])
        XCTAssertEqual(cases.count, 19)
        for entry in cases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let receiverSchedule: LocalRoutineSchedule?
            if let rawSched = entry["receiver_schedule"] as? [String: Any] {
                receiverSchedule = try Self.parseSchedule(rawSched)
            } else {
                receiverSchedule = nil
            }
            let input = EtiquettePolicyInput(
                nowMs: try XCTUnwrap(Self.int64Value(entry["now_ms"])),
                createdAtMs: try XCTUnwrap(Self.int64Value(entry["created_at_ms"])),
                accountState: EtiquetteAccountState.fromWire(entry["account_state"] as? String),
                isBlocked: try XCTUnwrap(entry["is_blocked"] as? Bool),
                hasUnreviewedIdentityChange: try XCTUnwrap(entry["has_unreviewed_identity_change"] as? Bool),
                isNonTimelineControl: try XCTUnwrap(entry["is_non_timeline_control"] as? Bool),
                isChatMuted: try XCTUnwrap(entry["is_chat_muted"] as? Bool),
                isTrusted: try XCTUnwrap(entry["is_trusted"] as? Bool),
                isGuestPeer: try XCTUnwrap(entry["is_guest_peer"] as? Bool),
                osFocusActive: try XCTUnwrap(entry["os_focus_active"] as? Bool),
                contactOverride: ContactEtiquetteOverride.fromWire(entry["contact_override"] as? String),
                vipUrgentOnly: try XCTUnwrap(entry["vip_urgent_only"] as? Bool),
                globalUrgentKnockEnabled: try XCTUnwrap(entry["global_urgent_knock_enabled"] as? Bool),
                lastUrgentKnockAtMs: Self.int64Value(entry["last_urgent_knock_at_ms"]),
                receiverSchedule: receiverSchedule,
                senderMode: try XCTUnwrap(EtiquetteMode(rawValue: try XCTUnwrap(entry["sender_mode"] as? String))),
                senderDeliverAtMs: Self.int64Value(entry["sender_deliver_at_ms"]),
                isRepeatedBurst: try XCTUnwrap(entry["is_repeated_burst"] as? Bool),
                allowCustomSound: try XCTUnwrap(entry["allow_custom_sound"] as? Bool)
            )
            let decision = EtiquettePolicy.resolve(input)
            XCTAssertEqual(decision.action.rawValue, try XCTUnwrap(entry["expected_action"] as? String), name)
            XCTAssertEqual(decision.reason, try XCTUnwrap(entry["expected_reason"] as? String), name)
            XCTAssertEqual(decision.deliverAlertAtMs, Self.int64Value(entry["expected_deliver_at_ms"]), name)
            XCTAssertEqual(decision.sound.rawValue, try XCTUnwrap(entry["expected_sound"] as? String), name)
            XCTAssertEqual(
                decision.interruption.rawValue,
                try XCTUnwrap(entry["expected_interruption"] as? String),
                name
            )
            XCTAssertEqual(decision.isUrgentKnock, try XCTUnwrap(entry["expected_is_urgent_knock"] as? Bool), name)
            XCTAssertEqual(
                decision.senderSeesHoldStatus,
                try XCTUnwrap(entry["expected_sender_sees_hold_status"] as? Bool),
                name
            )
        }
    }

    func testHeldToReleasedStateMachineAndCancellationScenariosMatchGoldenVectors() throws {
        let root = try Self.loadVectors()
        let scenarios = try XCTUnwrap(root["held_to_released_state_machine_cases"] as? [[String: Any]])
        XCTAssertEqual(scenarios.count, 7)
        for sc in scenarios {
            let name = try XCTUnwrap(sc["name"] as? String)
            let initial = try XCTUnwrap(sc["initial"] as? [String: Any])
            var state = DeferredThreadState(
                releasedUnreadCount: Int(try XCTUnwrap(Self.int64Value(initial["released_unread"]))),
                manualUnread: try XCTUnwrap(initial["manual_unread"] as? Bool),
                archived: try XCTUnwrap(initial["archived"] as? Bool),
                muted: try XCTUnwrap(initial["muted"] as? Bool)
            )
            let steps = try XCTUnwrap(sc["steps"] as? [[String: Any]])
            for (idx, step) in steps.enumerated() {
                let label = "\(name)#\(idx)"
                let event: DeferredThreadEvent
                switch try XCTUnwrap(step["event"] as? String) {
                case "incoming_deferred":
                    event = .incomingDeferredHold(
                        messageId: try XCTUnwrap(step["message_id"] as? String),
                        releaseAtMs: try XCTUnwrap(Self.int64Value(step["release_at_ms"])),
                        nowMs: try XCTUnwrap(Self.int64Value(step["now_ms"]))
                    )
                case "incoming_whisper":
                    event = .incomingWhisper(messageId: try XCTUnwrap(step["message_id"] as? String))
                case "incoming_immediate":
                    event = .incomingImmediateAlert(messageId: try XCTUnwrap(step["message_id"] as? String))
                case "advance_clock":
                    event = .advanceClock(nowMs: try XCTUnwrap(Self.int64Value(step["now_ms"])))
                case "open_thread":
                    event = .openOrReadThread
                case "set_muted":
                    event = .setMuted(try XCTUnwrap(step["muted"] as? Bool))
                case "peer_blocked":
                    event = .peerBlockedOrIdentityChanged
                case "delete_or_expire_message":
                    event = .deleteOrExpireMessage(messageId: try XCTUnwrap(step["message_id"] as? String))
                case "account_erased":
                    event = .accountSignedOutOrErased
                case "manual_release_now":
                    event = .manualReleaseNow
                default:
                    XCTFail("Unknown step event in \(label)")
                    return
                }
                state = DeferredThreadStateMachine.step(state: state, event: event)
                XCTAssertEqual(
                    state.visibleUnreadCount,
                    Int(try XCTUnwrap(Self.int64Value(step["expected_visible_unread"]))),
                    label
                )
                XCTAssertEqual(state.showsUnreadDot, try XCTUnwrap(step["expected_shows_unread"] as? Bool), label)
                XCTAssertEqual(
                    state.appBadgeContribution,
                    Int(try XCTUnwrap(Self.int64Value(step["expected_badge"]))),
                    label
                )
                XCTAssertEqual(state.archived, try XCTUnwrap(step["expected_archived"] as? Bool), label)
                XCTAssertEqual(
                    state.heldMessages.count,
                    Int(try XCTUnwrap(Self.int64Value(step["expected_held_count"]))),
                    label
                )
                XCTAssertEqual(state.pendingOsAlarmAtMs, Self.int64Value(step["expected_pending_alarm_ms"]), label)
                XCTAssertEqual(
                    state.firedNotificationsCount,
                    Int(try XCTUnwrap(Self.int64Value(step["expected_fired_notifications"]))),
                    label
                )
                if let expCollapsed = Self.int64Value(step["expected_last_collapsed_count"]) {
                    XCTAssertEqual(state.lastCollapsedNotificationCount, Int(expCollapsed), label)
                }
            }
        }
    }

    func testSecurityLifecycleAndSerializationEdgeInvariantsHold() throws {
        let payload = EtiquettePayload(
            mode: .defer,
            bucket: .midMorning,
            deliverAlertAtMs: 1_768_500_000_000,
            targetTz: "Asia/Tokyo",
            note: "should-never-serialize"
        )
        let wire = payload.canonicalJSONString
        XCTAssertFalse(wire.contains("should-never-serialize"))
        let decoded = EtiquettePayload.decodeWire(
            json: wire,
            createdAtMs: 1_768_490_000_000,
            transportSilent: false
        )
        XCTAssertEqual(decoded.payload?.mode, .defer)
        XCTAssertEqual(decoded.payload?.deliverAlertAtMs, 1_768_500_000_000)

        let sched = LocalRoutineSchedule(
            tz: "UTC",
            blocks: [
                LocalRoutineBlock(
                    id: "sleep",
                    kind: .downtime,
                    zone: .sleeping,
                    vibe: .quiet,
                    days: WeekdayMask.allDays,
                    startMin: 0,
                    endMin: 420
                )
            ],
            exception: LocalRoutineException(
                kind: .zoneOverride,
                zone: .travel,
                vibe: .around,
                expiresAtMs: 50_000_000
            )
        )
        let eval = LocalRoutineEngine.evaluate(schedule: sched, nowMs: 3_600_000)
        XCTAssertTrue(eval.isAlertHolding)
        XCTAssertEqual(eval.zone, .travel)
        XCTAssertEqual(eval.vibe, .around)

        var state = DeferredThreadState(manualUnread: true, archived: false, muted: false)
        XCTAssertEqual(state.appBadgeContribution, 1)
        state = DeferredThreadStateMachine.step(state: state, event: .incomingControl)
        XCTAssertEqual(state.appBadgeContribution, 1)
        state = DeferredThreadStateMachine.step(
            state: state,
            event: .incomingDeferredHold(messageId: "dup-1", releaseAtMs: 5_000, nowMs: 1_000)
        )
        state = DeferredThreadStateMachine.step(
            state: state,
            event: .incomingDeferredHold(messageId: "dup-1", releaseAtMs: 5_000, nowMs: 1_100)
        )
        XCTAssertEqual(state.heldMessages.count, 1)
        state = DeferredThreadStateMachine.step(
            state: state,
            event: .advanceClock(nowMs: 6_000, isBlocked: true)
        )
        XCTAssertEqual(state.heldMessages.count, 0)
        XCTAssertEqual(state.firedNotificationsCount, 0)

        let immediate = DeferredThreadStateMachine.step(
            state: DeferredThreadState(),
            event: .incomingDeferredHold(messageId: "past-1", releaseAtMs: 1_000, nowMs: 2_000)
        )
        XCTAssertEqual(immediate.visibleUnreadCount, 1)
        XCTAssertEqual(immediate.firedNotificationsCount, 1)

        let guestDecision = EtiquettePolicy.resolve(
            EtiquettePolicyInput(
                nowMs: 10_000,
                createdAtMs: 10_000,
                isTrusted: true,
                isGuestPeer: true,
                contactOverride: .vip,
                globalUrgentKnockEnabled: true,
                senderMode: .urgentKnock,
                allowCustomSound: true
            )
        )
        XCTAssertEqual(guestDecision.action, .gate)
        XCTAssertEqual(guestDecision.sound, .none)
        XCTAssertFalse(guestDecision.isUrgentKnock)
    }

    func testDeriveServerQuietWindowDisablesWhenNoValidDowntimeBlocksExist() {
        let nowMs: Int64 = 1_767_225_600_000
        let emptyOptIn = LocalRoutineSchedule(
            tz: "America/New_York",
            blocks: [],
            shareRoutineHint: false,
            serverQuietWindowEnabled: true,
            exception: nil
        )
        let derivedEmpty = LocalRoutineEngine.deriveServerQuietWindow(schedule: emptyOptIn, nowMs: nowMs)
        XCTAssertFalse(derivedEmpty.enabled)
        XCTAssertTrue(derivedEmpty.blocksUtc.isEmpty)

        // Non-downtime blocks only MUST also produce enabled == false so PUT /v1/devices/quiet-window never 400s.
        let focusOnly = LocalRoutineSchedule(
            tz: "UTC",
            blocks: [
                LocalRoutineBlock(
                    id: "work-1", kind: .focus, zone: .work, vibe: .quiet,
                    days: 0x7F, startMin: 540, endMin: 1020
                )
            ],
            shareRoutineHint: false,
            serverQuietWindowEnabled: true,
            exception: nil
        )
        let derivedFocusOnly = LocalRoutineEngine.deriveServerQuietWindow(schedule: focusOnly, nowMs: nowMs)
        XCTAssertFalse(derivedFocusOnly.enabled)
        XCTAssertTrue(derivedFocusOnly.blocksUtc.isEmpty)

        // Valid downtime block keeps enabled == true.
        let withDowntime = LocalRoutineSchedule(
            tz: "UTC",
            blocks: [
                LocalRoutineBlock(
                    id: "sleep-1", kind: .downtime, zone: .home, vibe: .quiet,
                    days: 0x7F, startMin: 1380, endMin: 420
                )
            ],
            shareRoutineHint: false,
            serverQuietWindowEnabled: true,
            exception: nil
        )
        let derivedWithDowntime = LocalRoutineEngine.deriveServerQuietWindow(schedule: withDowntime, nowMs: nowMs)
        XCTAssertTrue(derivedWithDowntime.enabled)
        XCTAssertFalse(derivedWithDowntime.blocksUtc.isEmpty)
    }
}
