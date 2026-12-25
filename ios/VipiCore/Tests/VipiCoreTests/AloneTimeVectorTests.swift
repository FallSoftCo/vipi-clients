import Foundation
import VipiCore
import XCTest

/// Verifies 100% of shared canonical golden vectors in `qa/protocol/alone-time-vectors-v1.json`
/// (`>= 85` vectors, shared byte-for-byte with Android `:core:test`) against VipiCore AloneTime,
/// LocalRoutine, and Etiquette engines.
final class AloneTimeVectorTests: XCTestCase {
    private static func loadVectors() throws -> [String: Any] {
        let fileURL = URL(fileURLWithPath: #filePath)
        let repoRoot =
            fileURL
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
        let fixtureURL =
            repoRoot
            .appendingPathComponent("qa")
            .appendingPathComponent("protocol")
            .appendingPathComponent("alone-time-vectors-v1.json")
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

    private static func parseTrust(_ raw: [String: Any]) throws -> EtiquetteTrustContext {
        EtiquetteTrustContext(
            isTrusted: try XCTUnwrap(raw["is_trusted"] as? Bool),
            isBlocked: try XCTUnwrap(raw["is_blocked"] as? Bool),
            isGuest: try XCTUnwrap(raw["is_guest"] as? Bool),
            hasUnreviewedIdentityChange: try XCTUnwrap(
                raw["has_unreviewed_identity_change"] as? Bool
            )
        )
    }

    private static func parseSchedule(_ raw: [String: Any]) throws -> LocalRoutineSchedule {
        let exception: LocalRoutineException?
        if let ex = raw["exception"] as? [String: Any] {
            let kind = try XCTUnwrap(
                LocalRoutineExceptionKind(rawValue: try XCTUnwrap(ex["kind"] as? String))
            )
            let zone = try XCTUnwrap(VipiTownZone(rawValue: try XCTUnwrap(ex["zone"] as? String)))
            let vibe = try XCTUnwrap(VipiTownVibe(rawValue: try XCTUnwrap(ex["vibe"] as? String)))
            let expiresAt = try XCTUnwrap(int64Value(ex["expires_at_ms"]))
            exception = LocalRoutineException(
                kind: kind,
                zone: zone,
                vibe: vibe,
                expiresAtMs: expiresAt
            )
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

    func testProtocolConstantsVectorCountAndBackupStrippingMatchGoldenVectors() throws {
        let root = try Self.loadVectors()
        XCTAssertEqual(Self.int64Value(root["schema_version"]), Int64(AloneTimeConstants.schemaVersion))
        let declaredTotal = Int(try XCTUnwrap(Self.int64Value(root["total_vector_count"])))
        XCTAssertGreaterThanOrEqual(declaredTotal, 85)

        let sectionKeys = [
            "vip_bypass_validation_cases",
            "vip_etiquette_delivery_cases",
            "session_lifecycle_scenario_cases",
            "sanctuary_presentation_cases",
            "shelf_validation_cases",
            "moments_kept_ledger_cases",
            "escalating_waiting_room_and_micro_interrupt_cases",
            "ios_device_activity_and_app_group_cases",
            "android_usage_stats_degradation_cases"
        ]
        var actualSum = 0
        for key in sectionKeys {
            let arr = try XCTUnwrap(root[key] as? [[String: Any]], key)
            actualSum += arr.count
        }
        XCTAssertEqual(actualSum, declaredTotal)
        XCTAssertEqual(actualSum, 104)

        let c = try XCTUnwrap(root["constants"] as? [String: Any])
        XCTAssertEqual(Self.int64Value(c["max_vip_peers"]), Int64(AloneTimeConstants.maxVipPeers))
        XCTAssertEqual(Self.int64Value(c["max_shelf_items"]), Int64(AloneTimeConstants.maxShelfItems))
        XCTAssertEqual(Self.int64Value(c["min_session_duration_ms"]), AloneTimeConstants.minSessionDurationMs)
        XCTAssertEqual(
            Self.int64Value(c["default_manual_duration_ms"]),
            AloneTimeConstants.defaultManualDurationMs
        )
        XCTAssertEqual(Self.int64Value(c["max_session_duration_ms"]), AloneTimeConstants.maxSessionDurationMs)
        XCTAssertEqual(
            Self.int64Value(c["quick_check_pass_duration_ms"]),
            AloneTimeConstants.quickCheckPassDurationMs
        )
        XCTAssertEqual(
            Self.int64Value(c["max_quick_check_passes_per_window"]),
            Int64(AloneTimeConstants.maxQuickCheckPassesPerWindow)
        )
        XCTAssertEqual(
            Self.int64Value(c["early_exit_auto_cooldown_ms"]),
            AloneTimeConstants.earlyExitAutoCooldownMs
        )
        XCTAssertEqual(
            Self.int64Value(c["min_meaningful_moment_ms"]),
            AloneTimeConstants.minMeaningfulMomentMs
        )
        XCTAssertEqual(
            Self.int64Value(c["haptic_breath_inhale_sec"]),
            Int64(AloneTimeConstants.hapticBreathInhaleSec)
        )
        XCTAssertEqual(
            Self.int64Value(c["haptic_breath_exhale_sec"]),
            Int64(AloneTimeConstants.hapticBreathExhaleSec)
        )
        let waits = try XCTUnwrap(c["escalating_wait_seconds"] as? [NSNumber]).map(\.intValue)
        XCTAssertEqual(waits, AloneTimeConstants.escalatingWaitSeconds)
        XCTAssertEqual(
            Self.int64Value(c["ios_device_activity_min_interval_min"]),
            Int64(AloneTimeConstants.iosDeviceActivityMinIntervalMin)
        )
        XCTAssertEqual(
            Self.int64Value(c["min_drift_threshold_sec"]),
            Int64(AloneTimeConstants.minDriftThresholdSec)
        )
        XCTAssertEqual(
            Self.int64Value(c["default_drift_threshold_sec"]),
            Int64(AloneTimeConstants.defaultDriftThresholdSec)
        )
        XCTAssertEqual(
            Self.int64Value(c["max_drift_threshold_sec"]),
            Int64(AloneTimeConstants.maxDriftThresholdSec)
        )
        XCTAssertEqual(
            Self.int64Value(c["max_app_group_snapshot_bytes"]),
            Int64(AloneTimeConstants.maxAppGroupSnapshotBytes)
        )
        XCTAssertEqual(
            Self.int64Value(c["max_opaque_token_hashes"]),
            Int64(AloneTimeConstants.maxOpaqueTokenHashes)
        )

        let stripped = Set(try XCTUnwrap(c["history_backup_stripped_vault_kinds"] as? [String]))
        XCTAssertEqual(stripped, AloneTimeConstants.historyBackupStrippedVaultKinds)
        for kind in stripped {
            XCTAssertTrue(AloneTimeSessionEngine.shouldStripVaultKindFromBackup(kind))
        }
        XCTAssertTrue(AloneTimeSessionEngine.shouldStripVaultKindFromBackup("deferred-alert"))
        XCTAssertFalse(AloneTimeSessionEngine.shouldStripVaultKindFromBackup("alone-time-shelf"))

        let allVault = Set(try XCTUnwrap(c["all_local_vault_kinds"] as? [String]))
        XCTAssertEqual(allVault, AloneTimeConstants.allLocalVaultKinds)
        let appGroupKeys = Set(try XCTUnwrap(c["app_group_snapshot_keys"] as? [String]))
        XCTAssertEqual(appGroupKeys, AloneTimeConstants.appGroupSnapshotKeys)
    }

    func testVipBypassValidationAndEtiquetteDeliveryMatchGoldenVectors() throws {
        let root = try Self.loadVectors()
        let valCases = try XCTUnwrap(root["vip_bypass_validation_cases"] as? [[String: Any]])
        XCTAssertEqual(valCases.count, 12)
        for entry in valCases {
            let id = try XCTUnwrap(entry["id"] as? String)
            let rawCandidates = try XCTUnwrap(entry["candidates"] as? [[String: Any]])
            let candidates = try rawCandidates.map { c in
                AloneTimeVipCandidate(
                    peerId: try XCTUnwrap(c["peer_id"] as? String),
                    trust: try Self.parseTrust(try XCTUnwrap(c["trust"] as? [String: Any])),
                    isPendingMessageRequest: try XCTUnwrap(c["is_pending_request"] as? Bool)
                )
            }
            let res = AloneTimeVipPolicy.validateCandidates(
                selfPeerId: try XCTUnwrap(entry["self_peer_id"] as? String),
                candidates: candidates
            )
            XCTAssertEqual(
                res.acceptedPeerIds,
                try XCTUnwrap(entry["expected_accepted"] as? [String]),
                id
            )
            let expRejected = try XCTUnwrap(entry["expected_rejected"] as? [[String: Any]]).map { r in
                AloneTimeVipRejection(
                    peerId: (r["peer_id"] as? String) ?? "",
                    reason: (r["reason"] as? String) ?? ""
                )
            }
            XCTAssertEqual(res.rejected, expRejected, id)
        }

        let delCases = try XCTUnwrap(root["vip_etiquette_delivery_cases"] as? [[String: Any]])
        XCTAssertEqual(delCases.count, 12)
        for entry in delCases {
            let id = try XCTUnwrap(entry["id"] as? String)
            let baseInput = EtiquettePolicyInput(
                nowMs: try XCTUnwrap(Self.int64Value(entry["now_ms"])),
                createdAtMs: try XCTUnwrap(Self.int64Value(entry["created_at_ms"])),
                accountState: EtiquetteAccountState.fromWire(entry["account_state"] as? String),
                contactOverride: ContactEtiquetteOverride.fromWire(
                    entry["contact_override"] as? String
                ),
                vipUrgentOnly: try XCTUnwrap(entry["vip_urgent_only"] as? Bool),
                globalUrgentKnockEnabled: try XCTUnwrap(
                    entry["global_urgent_knock_enabled"] as? Bool
                ),
                senderMode: try XCTUnwrap(
                    EtiquetteMode(rawValue: try XCTUnwrap(entry["sender_mode"] as? String))
                ),
                isRepeatedBurst: try XCTUnwrap(entry["is_repeated_burst"] as? Bool),
                allowCustomSound: try XCTUnwrap(entry["allow_custom_sound"] as? Bool)
            )
            let decision = AloneTimeVipPolicy.resolveIncomingDelivery(
                AloneTimeVipDeliveryInput(
                    selfPeerId: try XCTUnwrap(entry["self_peer_id"] as? String),
                    senderPeerId: try XCTUnwrap(entry["sender_peer_id"] as? String),
                    configuredVipPeerIds: try XCTUnwrap(entry["configured_vips"] as? [String]),
                    senderTrust: try Self.parseTrust(
                        try XCTUnwrap(entry["sender_trust"] as? [String: Any])
                    ),
                    isPendingMessageRequest: try XCTUnwrap(entry["is_pending_request"] as? Bool),
                    aloneTimeSchedule: try Self.parseSchedule(
                        try XCTUnwrap(entry["schedule"] as? [String: Any])
                    ),
                    etiquetteInput: baseInput
                )
            )
            XCTAssertEqual(
                decision.action.rawValue,
                try XCTUnwrap(entry["expected_action"] as? String),
                id
            )
            XCTAssertEqual(decision.reason, try XCTUnwrap(entry["expected_reason"] as? String), id)
            XCTAssertEqual(
                decision.deliverAlertAtMs,
                Self.int64Value(entry["expected_deliver_at_ms"]),
                id
            )
            XCTAssertEqual(
                decision.sound.rawValue,
                try XCTUnwrap(entry["expected_sound"] as? String),
                id
            )
            XCTAssertEqual(
                decision.interruption.rawValue,
                try XCTUnwrap(entry["expected_interruption"] as? String),
                id
            )
            XCTAssertEqual(
                decision.isUrgentKnock,
                try XCTUnwrap(entry["expected_is_urgent_knock"] as? Bool),
                id
            )
            XCTAssertEqual(
                decision.senderSeesHoldStatus,
                try XCTUnwrap(entry["expected_sender_sees_hold"] as? Bool),
                id
            )
        }
    }

    func testSessionLifecycleStateMachineAndLocalRoutineProjectionMatchGoldenVectors() throws {
        let root = try Self.loadVectors()
        let scenarios = try XCTUnwrap(
            root["session_lifecycle_scenario_cases"] as? [[String: Any]]
        )
        XCTAssertEqual(scenarios.count, 14)
        for sc in scenarios {
            let scId = try XCTUnwrap(sc["id"] as? String)
            let baseSchedule = try Self.parseSchedule(
                try XCTUnwrap(sc["schedule"] as? [String: Any])
            )
            var state = AloneTimeSessionState()
            let steps = try XCTUnwrap(sc["steps"] as? [[String: Any]])
            for (idx, step) in steps.enumerated() {
                let label = "\(scId)#\(idx)"
                let nowMs = try XCTUnwrap(Self.int64Value(step["now_ms"]))
                let event: AloneTimeSessionEvent
                switch try XCTUnwrap(step["event"] as? String) {
                case "manual_start":
                    event = .manualStart(
                        nowMs: nowMs,
                        durationMs: try XCTUnwrap(Self.int64Value(step["duration_ms"])),
                        zone: try XCTUnwrap(
                            VipiTownZone(rawValue: try XCTUnwrap(step["zone"] as? String))
                        ),
                        vibe: try XCTUnwrap(
                            VipiTownVibe(rawValue: try XCTUnwrap(step["vibe"] as? String))
                        )
                    )
                case "sync_routine":
                    event = .syncWithLocalRoutine(
                        nowMs: nowMs,
                        schedule: baseSchedule,
                        autoActivateOnAlertHold: try XCTUnwrap(step["auto_activate"] as? Bool)
                    )
                case "record_drift":
                    event = .recordDriftDetected(nowMs: nowMs)
                case "request_quick_check":
                    event = .requestQuickCheckPass(nowMs: nowMs)
                case "advance_clock":
                    event = .advanceClock(
                        nowMs: nowMs,
                        enableEndWindowReflection: try XCTUnwrap(step["enable_reflection"] as? Bool)
                    )
                case "resume_from_reflection":
                    event = .resumeFromReflection(nowMs: nowMs)
                case "complete_reflection":
                    event = .completeReflection(nowMs: nowMs)
                case "early_exit":
                    event = .earlyExitOneTap(
                        nowMs: nowMs,
                        cooldownDurationMs: try XCTUnwrap(Self.int64Value(step["cooldown_ms"]))
                    )
                case "account_erased":
                    event = .accountSignedOutOrErased
                default:
                    XCTFail("Unknown lifecycle event in \(label)")
                    return
                }
                state = AloneTimeSessionEngine.step(state: state, event: event)
                XCTAssertEqual(
                    state.phase.rawValue,
                    try XCTUnwrap(step["expected_phase"] as? String),
                    label
                )
                XCTAssertEqual(
                    state.source.rawValue,
                    try XCTUnwrap(step["expected_source"] as? String),
                    label
                )
                XCTAssertEqual(
                    state.sessionEndsAtMs,
                    Self.int64Value(step["expected_session_ends_at_ms"]),
                    label
                )
                XCTAssertEqual(
                    state.quickCheckEndsAtMs,
                    Self.int64Value(step["expected_quick_check_ends_at_ms"]),
                    label
                )
                XCTAssertEqual(
                    state.anchorPingAtMs,
                    Self.int64Value(step["expected_anchor_ping_at_ms"]),
                    label
                )
                XCTAssertEqual(
                    state.cooldownEndsAtMs,
                    Self.int64Value(step["expected_cooldown_ends_at_ms"]),
                    label
                )
                XCTAssertEqual(
                    state.driftCountInWindow,
                    Int(try XCTUnwrap(Self.int64Value(step["expected_drift_count"]))),
                    label
                )
                XCTAssertEqual(
                    state.quickChecksUsedInWindow,
                    Int(try XCTUnwrap(Self.int64Value(step["expected_quick_checks_used"]))),
                    label
                )
                XCTAssertEqual(
                    state.pendingUnwindJournalOffer,
                    try XCTUnwrap(step["expected_pending_unwind"] as? Bool),
                    label
                )

                let projected = AloneTimeSessionEngine.projectOntoRoutineSchedule(
                    schedule: baseSchedule,
                    state: state,
                    nowMs: nowMs
                )
                let routineEval = LocalRoutineEngine.evaluate(schedule: projected, nowMs: nowMs)
                XCTAssertEqual(
                    routineEval.isAlertHolding,
                    try XCTUnwrap(step["expected_routine_holds_alerts"] as? Bool),
                    label
                )
            }
        }
    }

    func testSanctuaryPresentationShelfAndMomentsKeptLedgerMatchGoldenVectors() throws {
        let root = try Self.loadVectors()
        let sancCases = try XCTUnwrap(root["sanctuary_presentation_cases"] as? [[String: Any]])
        XCTAssertEqual(sancCases.count, 10)
        for entry in sancCases {
            let id = try XCTUnwrap(entry["id"] as? String)
            let phase = try XCTUnwrap(
                AloneTimePhase(rawValue: try XCTUnwrap(entry["phase"] as? String))
            )
            let sessionState = AloneTimeSessionState(
                phase: phase,
                source: phase.isSanctuaryActive ? .manual : .none,
                zone: try XCTUnwrap(
                    VipiTownZone(rawValue: try XCTUnwrap(entry["zone"] as? String))
                ),
                vibe: try XCTUnwrap(
                    VipiTownVibe(rawValue: try XCTUnwrap(entry["vibe"] as? String))
                ),
                sessionEndsAtMs: Self.int64Value(entry["session_ends_at_ms"])
            )
            let rawThreads = try XCTUnwrap(entry["threads"] as? [[String: Any]])
            let threads = try rawThreads.map { t in
                SanctuaryChatCandidate(
                    threadId: try XCTUnwrap(t["thread_id"] as? String),
                    peerId: t["peer_id"] as? String,
                    isMeThread: try XCTUnwrap(t["is_me"] as? Bool),
                    hasUrgentBreakthrough: try XCTUnwrap(t["has_urgent"] as? Bool)
                )
            }
            let projected = SanctuaryPresentationProjector.project(
                SanctuaryPresentationInput(
                    nowMs: try XCTUnwrap(Self.int64Value(entry["now_ms"])),
                    sessionState: sessionState,
                    schedule: try Self.parseSchedule(
                        try XCTUnwrap(entry["schedule"] as? [String: Any])
                    ),
                    validatedVipPeerIds: try XCTUnwrap(entry["vips"] as? [String]),
                    threads: threads,
                    shareAmbientStatus: try XCTUnwrap(entry["share_ambient"] as? Bool),
                    ambientPreset: try XCTUnwrap(
                        AloneTimeAmbientPreset(
                            rawValue: try XCTUnwrap(entry["ambient_preset"] as? String)
                        )
                    ),
                    rounding: try XCTUnwrap(
                        AloneTimeRoundingGranularity(
                            rawValue: try XCTUnwrap(entry["rounding"] as? String)
                        )
                    )
                )
            )
            XCTAssertEqual(
                projected.isSanctuaryActive,
                try XCTUnwrap(entry["expected_sanctuary_active"] as? Bool),
                id
            )
            XCTAssertEqual(
                projected.useWarmDesaturatedPalette,
                try XCTUnwrap(entry["expected_warm_palette"] as? Bool),
                id
            )
            XCTAssertEqual(
                projected.hideUnreadBadgeCounts,
                try XCTUnwrap(entry["expected_hide_badges"] as? Bool),
                id
            )
            XCTAssertEqual(
                projected.foldNonUrgentChats,
                try XCTUnwrap(entry["expected_fold_chats"] as? Bool),
                id
            )
            XCTAssertEqual(
                projected.visibleThreadIds,
                try XCTUnwrap(entry["expected_visible_threads"] as? [String]),
                id
            )
            XCTAssertEqual(
                projected.foldedNonUrgentChatCount,
                Int(try XCTUnwrap(Self.int64Value(entry["expected_folded_count"]))),
                id
            )
            XCTAssertEqual(
                projected.vipiTownZone.rawValue,
                try XCTUnwrap(entry["expected_zone"] as? String),
                id
            )
            XCTAssertEqual(
                projected.vipiTownVibe.rawValue,
                try XCTUnwrap(entry["expected_vibe"] as? String),
                id
            )
            XCTAssertEqual(
                projected.emittedAmbientPreset.rawValue,
                try XCTUnwrap(entry["expected_emitted_preset"] as? String),
                id
            )
            XCTAssertEqual(
                projected.aloneTimeUntilMs,
                Self.int64Value(entry["expected_until_ms"]),
                id
            )
        }

        let shelfCases = try XCTUnwrap(root["shelf_validation_cases"] as? [[String: Any]])
        XCTAssertEqual(shelfCases.count, 12)
        for entry in shelfCases {
            let id = try XCTUnwrap(entry["id"] as? String)
            let rawCandidates = try XCTUnwrap(entry["candidates"] as? [[String: Any]])
            let candidates = try rawCandidates.map { c in
                AloneTimeShelfItem(
                    id: try XCTUnwrap(c["id"] as? String),
                    kind: try XCTUnwrap(
                        AloneTimeShelfKind(rawValue: try XCTUnwrap(c["kind"] as? String))
                    ),
                    targetRef: try XCTUnwrap(c["target_ref"] as? String),
                    durationMinutes: Int(try XCTUnwrap(Self.int64Value(c["duration_min"])))
                )
            }
            let res = AloneTimeShelfValidator.buildShelf(candidates: candidates)
            XCTAssertEqual(
                res.shelf.items.map(\.id),
                try XCTUnwrap(entry["expected_kept_ids"] as? [String]),
                id
            )
            let expRejected = try XCTUnwrap(entry["expected_rejected"] as? [[String: Any]]).map { r in
                AloneTimeShelfRejection(
                    id: (r["id"] as? String) ?? "",
                    reason: (r["reason"] as? String) ?? ""
                )
            }
            XCTAssertEqual(res.rejected, expRejected, id)
        }

        let ledgerCases = try XCTUnwrap(root["moments_kept_ledger_cases"] as? [[String: Any]])
        XCTAssertEqual(ledgerCases.count, 10)
        for entry in ledgerCases {
            let id = try XCTUnwrap(entry["id"] as? String)
            if let rawParseJson = entry["parse_json"] as? String {
                let parsed = MomentsKeptLedger.parseLocalJson(rawParseJson)
                if !(try XCTUnwrap(entry["expected_valid_json"] as? Bool)) {
                    XCTAssertNil(parsed, id)
                    continue
                }
                let unwrapped = try XCTUnwrap(parsed, id)
                XCTAssertEqual(unwrapped.canonicalJSONString, rawParseJson, id)
                try Self.assertLedgerMatches(id: id, entry: entry, ledger: unwrapped)
            } else {
                var ledger = MomentsKeptLedger.empty
                let rawEvents = try XCTUnwrap(entry["events"] as? [[String: Any]])
                for ev in rawEvents {
                    switch try XCTUnwrap(ev["type"] as? String) {
                    case "session_ended":
                        ledger = ledger.apply(
                            .sessionEnded(
                                elapsedDurationMs: try XCTUnwrap(
                                    Self.int64Value(ev["elapsed_ms"])
                                ),
                                epochDay: Int(try XCTUnwrap(Self.int64Value(ev["epoch_day"])))
                            )
                        )
                    case "off_ramp":
                        ledger = ledger.apply(
                            .shelfOffRampEnjoyed(
                                kind: try XCTUnwrap(
                                    AloneTimeShelfKind(
                                        rawValue: try XCTUnwrap(ev["kind"] as? String)
                                    )
                                ),
                                epochDay: Int(try XCTUnwrap(Self.int64Value(ev["epoch_day"])))
                            )
                        )
                    case "unwind_saved":
                        ledger = ledger.apply(
                            .unwindJournalSaved(
                                epochDay: Int(try XCTUnwrap(Self.int64Value(ev["epoch_day"])))
                            )
                        )
                    case "account_deleted":
                        ledger = ledger.apply(.accountDeletedOrErased)
                    default:
                        XCTFail("Unknown ledger event in \(id)")
                        return
                    }
                }
                let serialized = ledger.canonicalJSONString
                XCTAssertFalse(serialized.contains("streak"), id)
                XCTAssertEqual(MomentsKeptLedger.parseLocalJson(serialized), ledger, id)
                try Self.assertLedgerMatches(id: id, entry: entry, ledger: ledger)
            }
        }
    }

    func testAntiHabituationIosDeviceActivityAndAndroidUsageStatsMatchGoldenVectors() throws {
        let root = try Self.loadVectors()
        let antiCases = try XCTUnwrap(
            root["escalating_waiting_room_and_micro_interrupt_cases"] as? [[String: Any]]
        )
        XCTAssertEqual(antiCases.count, 14)
        for entry in antiCases {
            let id = try XCTUnwrap(entry["id"] as? String)
            switch try XCTUnwrap(entry["type"] as? String) {
            case "wait_only":
                let drift = Int(try XCTUnwrap(Self.int64Value(entry["drift_index"])))
                let expected = Int(try XCTUnwrap(Self.int64Value(entry["expected_wait_sec"])))
                XCTAssertEqual(
                    EscalatingWaitingRoom.waitDurationSeconds(driftIndexOneBased: drift),
                    expected,
                    id
                )
            case "sequence":
                let shelfIds = try XCTUnwrap(entry["shelf_ids"] as? [String])
                let shelf = AloneTimeShelf(
                    items: shelfIds.map { sid in
                        AloneTimeShelfItem(
                            id: sid,
                            kind: .mediaQueue,
                            targetRef: "q_ref",
                            durationMinutes: 15
                        )
                    }
                )
                var prevKind: MicroInterruptKind?
                var prevPrompt: String?
                var prevShelfId: String?
                let expSteps = try XCTUnwrap(entry["expected_steps"] as? [[String: Any]])
                for (idx, exp) in expSteps.enumerated() {
                    let label = "\(id)#\(idx)"
                    let dec = AntiHabituationSelector.select(
                        MicroInterruptSelectionInput(
                            sessionSeed: try XCTUnwrap(entry["session_seed"] as? String),
                            driftIndexOneBased: idx + 1,
                            mirrorOptInEnabled: try XCTUnwrap(entry["mirror_opt_in"] as? Bool),
                            cameraPermissionGranted: try XCTUnwrap(
                                entry["camera_granted"] as? Bool
                            ),
                            previousKind: prevKind,
                            previousPromptId: prevPrompt,
                            previousShelfItemId: prevShelfId,
                            shelf: shelf
                        )
                    )
                    if let prevKind {
                        XCTAssertNotEqual(dec.kind, prevKind, label)
                    }
                    if let prevPrompt, let currentPrompt = dec.reflectionPromptId {
                        XCTAssertNotEqual(currentPrompt, prevPrompt, label)
                    }
                    if let prevShelfId, shelf.items.count > 1 {
                        XCTAssertNotEqual(dec.suggestedShelfItemId, prevShelfId, label)
                    }
                    try Self.assertMicroInterruptMatches(label: label, exp: exp, dec: dec)
                    prevKind = dec.kind
                    prevPrompt = dec.nextTrackedPromptId
                    prevShelfId = dec.suggestedShelfItemId
                }
            case "single":
                let shelfIds = try XCTUnwrap(entry["shelf_ids"] as? [String])
                let shelf = AloneTimeShelf(
                    items: shelfIds.map { sid in
                        AloneTimeShelfItem(
                            id: sid,
                            kind: .mediaQueue,
                            targetRef: "q_ref",
                            durationMinutes: 15
                        )
                    }
                )
                let prevKind: MicroInterruptKind?
                if let pk = entry["prev_kind"] as? String {
                    prevKind = try XCTUnwrap(MicroInterruptKind(rawValue: pk))
                } else {
                    prevKind = nil
                }
                let dec = AntiHabituationSelector.select(
                    MicroInterruptSelectionInput(
                        sessionSeed: try XCTUnwrap(entry["session_seed"] as? String),
                        driftIndexOneBased: Int(
                            try XCTUnwrap(Self.int64Value(entry["drift_index"]))
                        ),
                        mirrorOptInEnabled: try XCTUnwrap(entry["mirror_opt_in"] as? Bool),
                        cameraPermissionGranted: try XCTUnwrap(entry["camera_granted"] as? Bool),
                        previousKind: prevKind,
                        previousPromptId: entry["prev_prompt"] as? String,
                        previousShelfItemId: entry["prev_shelf_id"] as? String,
                        shelf: shelf
                    )
                )
                let exp = try XCTUnwrap(entry["expected"] as? [String: Any])
                try Self.assertMicroInterruptMatches(label: id, exp: exp, dec: dec)
            default:
                XCTFail("Unknown anti-habituation vector type in \(id)")
            }
        }

        let iosCases = try XCTUnwrap(
            root["ios_device_activity_and_app_group_cases"] as? [[String: Any]]
        )
        XCTAssertEqual(iosCases.count, 10)
        for entry in iosCases {
            let id = try XCTUnwrap(entry["id"] as? String)
            switch try XCTUnwrap(entry["type"] as? String) {
            case "schedule_clamp":
                let plan = IosDeviceActivityPolicy.clampSchedule(
                    startMinOfDay: Int(try XCTUnwrap(Self.int64Value(entry["start_min"]))),
                    endMinOfDay: Int(try XCTUnwrap(Self.int64Value(entry["end_min"]))),
                    requestedDriftThresholdSec: Int(
                        try XCTUnwrap(Self.int64Value(entry["drift_threshold_sec"]))
                    ),
                    requestedWarningLeadSec: Int(
                        try XCTUnwrap(Self.int64Value(entry["warning_lead_sec"]))
                    )
                )
                XCTAssertEqual(
                    plan.startMinOfDay,
                    Int(try XCTUnwrap(Self.int64Value(entry["expected_start_min"]))),
                    id
                )
                XCTAssertEqual(
                    plan.effectiveEndMinOfDay,
                    Int(try XCTUnwrap(Self.int64Value(entry["expected_end_min"]))),
                    id
                )
                XCTAssertEqual(
                    plan.effectiveDurationMinutes,
                    Int(try XCTUnwrap(Self.int64Value(entry["expected_duration_min"]))),
                    id
                )
                XCTAssertEqual(
                    plan.clampedToMinFloor,
                    try XCTUnwrap(entry["expected_clamped"] as? Bool),
                    id
                )
                XCTAssertEqual(
                    plan.spansMidnight,
                    try XCTUnwrap(entry["expected_spans_midnight"] as? Bool),
                    id
                )
                XCTAssertEqual(
                    plan.effectiveDriftThresholdSec,
                    Int(try XCTUnwrap(Self.int64Value(entry["expected_drift_sec"]))),
                    id
                )
                XCTAssertEqual(
                    plan.effectiveWarningLeadSec,
                    Int(try XCTUnwrap(Self.int64Value(entry["expected_warning_sec"]))),
                    id
                )
                XCTAssertEqual(
                    plan.includesPastActivity,
                    try XCTUnwrap(entry["expected_includes_past"] as? Bool),
                    id
                )
            case "snapshot_hash_and_round_trip":
                let rawUtf8 = try XCTUnwrap(entry["raw_token_utf8"] as? String)
                let actualSha = IosGuardianAppGroupSnapshot.hashOpaqueToken(Data(rawUtf8.utf8))
                XCTAssertEqual(
                    actualSha,
                    try XCTUnwrap(entry["expected_token_sha256"] as? String),
                    id
                )
                let parsed = try XCTUnwrap(
                    IosGuardianAppGroupSnapshot.parseAndValidate(
                        try XCTUnwrap(entry["input_json"] as? String)
                    ),
                    id
                )
                XCTAssertEqual(
                    parsed.canonicalJSONString,
                    try XCTUnwrap(entry["expected_canonical_json"] as? String),
                    id
                )
            case "snapshot_validate":
                let parsed = IosGuardianAppGroupSnapshot.parseAndValidate(
                    try XCTUnwrap(entry["input_json"] as? String)
                )
                XCTAssertEqual(
                    parsed != nil,
                    try XCTUnwrap(entry["expected_valid"] as? Bool),
                    id
                )
            default:
                XCTFail("Unknown iOS vector type in \(id)")
            }
        }

        let androidCases = try XCTUnwrap(
            root["android_usage_stats_degradation_cases"] as? [[String: Any]]
        )
        XCTAssertEqual(androidCases.count, 10)
        for entry in androidCases {
            let id = try XCTUnwrap(entry["id"] as? String)
            let dec = AndroidGuardianHealthPolicy.evaluate(
                AndroidGuardianRuntimeInput(
                    sessionPhase: try XCTUnwrap(
                        AloneTimePhase(rawValue: try XCTUnwrap(entry["phase"] as? String))
                    ),
                    usageStatsPermissionGranted: try XCTUnwrap(
                        entry["usage_stats_granted"] as? Bool
                    ),
                    notificationsPermissionGranted: try XCTUnwrap(
                        entry["notifications_granted"] as? Bool
                    ),
                    overlayPermissionGranted: try XCTUnwrap(entry["overlay_granted"] as? Bool),
                    batterySaverActive: try XCTUnwrap(entry["battery_saver"] as? Bool),
                    fgsTimedOut: try XCTUnwrap(entry["fgs_timed_out"] as? Bool),
                    cumulativeForegroundDriftSec: Int(
                        try XCTUnwrap(Self.int64Value(entry["drift_sec"]))
                    ),
                    driftThresholdSec: Int(
                        try XCTUnwrap(Self.int64Value(entry["threshold_sec"]))
                    ),
                    accessibilityServiceRequested: try XCTUnwrap(
                        entry["accessibility_requested"] as? Bool
                    )
                )
            )
            XCTAssertEqual(
                dec.mode.rawValue,
                try XCTUnwrap(entry["expected_mode"] as? String),
                id
            )
            XCTAssertEqual(dec.reason, try XCTUnwrap(entry["expected_reason"] as? String), id)
            XCTAssertEqual(
                dec.shouldRunSpecialUseFgs,
                try XCTUnwrap(entry["expected_run_fgs"] as? Bool),
                id
            )
            XCTAssertEqual(
                dec.recommendedPollIntervalSec,
                Int(try XCTUnwrap(Self.int64Value(entry["expected_poll_sec"]))),
                id
            )
            XCTAssertEqual(
                dec.nudgeSurface.rawValue,
                try XCTUnwrap(entry["expected_nudge_surface"] as? String),
                id
            )
            XCTAssertEqual(
                dec.tier1SanctuaryPreserved,
                try XCTUnwrap(entry["expected_tier1_preserved"] as? Bool),
                id
            )
        }
    }

    func testFailClosedEdgeBranchesAndErasureInvariantsHold() {
        let erasurePlan = MomentsKeptLedger.buildErasurePlan()
        XCTAssertEqual(erasurePlan.vaultKindsToWipe, AloneTimeConstants.allLocalVaultKinds)
        XCTAssertEqual(erasurePlan.appGroupKeysToRemove, AloneTimeConstants.appGroupSnapshotKeys)
        XCTAssertTrue(erasurePlan.stopOsDeviceActivityMonitors)
        XCTAssertTrue(erasurePlan.stopAndroidSpecialUseFgs)
        XCTAssertTrue(erasurePlan.clearManagedSettingsShields)

        let inactive = AloneTimeSessionState()
        XCTAssertEqual(
            AloneTimeSessionEngine.step(state: inactive, event: .recordDriftDetected(nowMs: 1_000)),
            inactive
        )
        XCTAssertEqual(
            AloneTimeSessionEngine.step(
                state: inactive,
                event: .requestQuickCheckPass(nowMs: 1_000)
            ),
            inactive
        )
        XCTAssertEqual(
            AloneTimeSessionEngine.step(state: inactive, event: .completeReflection(nowMs: 1_000)),
            inactive
        )
        XCTAssertEqual(
            AloneTimeSessionEngine.step(
                state: inactive,
                event: .resumeFromReflection(nowMs: 1_000)
            ),
            inactive
        )
        XCTAssertEqual(
            AloneTimeSessionEngine.step(state: inactive, event: .earlyExitOneTap(nowMs: 1_000)),
            inactive
        )

        let started = AloneTimeSessionEngine.step(
            state: inactive,
            event: .manualStart(nowMs: 1_000, durationMs: 900_000)
        )
        let noReflectionEnd = AloneTimeSessionEngine.step(
            state: started,
            event: .advanceClock(nowMs: 901_000, enableEndWindowReflection: false)
        )
        XCTAssertEqual(noReflectionEnd.phase, .inactive)
        XCTAssertEqual(HapticBreathCadence().totalCycleSec, 10)

        let midnightPlan = IosDeviceActivityPolicy.clampSchedule(
            startMinOfDay: 1380,
            endMinOfDay: 1440,
            requestedDriftThresholdSec: 9_999,
            requestedWarningLeadSec: -10
        )
        XCTAssertEqual(midnightPlan.effectiveEndMinOfDay, 1440)
        XCTAssertFalse(midnightPlan.spansMidnight)
        XCTAssertEqual(midnightPlan.effectiveWarningLeadSec, 0)

        let validHash = IosGuardianAppGroupSnapshot.hashOpaqueToken(Data("tok-1".utf8))
        let baseSnap = IosGuardianAppGroupSnapshot(
            phase: .active,
            sessionEndsAtMs: 90_000,
            quickCheckEndsAtMs: 30_000,
            cooldownEndsAtMs: 120_000,
            driftCount: 0,
            driftThresholdSec: 600,
            opaqueTokenHashes: [validHash],
            shelfOffRampKinds: [.immersionBite]
        )
        XCTAssertEqual(
            IosGuardianAppGroupSnapshot.parseAndValidate(baseSnap.canonicalJSONString),
            baseSnap
        )
        XCTAssertNil(
            IosGuardianAppGroupSnapshot(
                version: 2,
                phase: .active,
                sessionEndsAtMs: nil,
                quickCheckEndsAtMs: nil,
                cooldownEndsAtMs: nil,
                driftCount: 0,
                driftThresholdSec: 600,
                opaqueTokenHashes: [],
                shelfOffRampKinds: []
            ).validated()
        )

        let holdingSched = LocalRoutineSchedule(
            tz: "UTC",
            blocks: [],
            exception: LocalRoutineException(
                kind: .aloneTime,
                zone: .home,
                vibe: .quiet,
                expiresAtMs: 100_000
            )
        )
        let cleared = AloneTimeSessionEngine.projectOntoRoutineSchedule(
            schedule: holdingSched,
            state: AloneTimeSessionState(),
            nowMs: 10_000
        )
        XCTAssertNil(cleared.exception)

        let expiredViaPass = AloneTimeSessionEngine.step(
            state: started,
            event: .requestQuickCheckPass(nowMs: 905_000)
        )
        XCTAssertEqual(expiredViaPass.phase, .reEntryReflection)
        let resumedExpired = AloneTimeSessionEngine.step(
            state: expiredViaPass,
            event: .resumeFromReflection(nowMs: 906_000)
        )
        XCTAssertEqual(resumedExpired.phase, .inactive)
    }

    private static func assertLedgerMatches(
        id: String,
        entry: [String: Any],
        ledger: MomentsKeptLedger
    ) throws {
        XCTAssertEqual(
            ledger.quietWindowsKept,
            Int(try XCTUnwrap(int64Value(entry["expected_quiet_windows"]))),
            id
        )
        XCTAssertEqual(
            ledger.mediaOffRampsEnjoyed,
            Int(try XCTUnwrap(int64Value(entry["expected_media"]))),
            id
        )
        XCTAssertEqual(
            ledger.offlineHobbiesEnjoyed,
            Int(try XCTUnwrap(int64Value(entry["expected_hobbies"]))),
            id
        )
        XCTAssertEqual(
            ledger.immersionBitesEnjoyed,
            Int(try XCTUnwrap(int64Value(entry["expected_immersion"]))),
            id
        )
        XCTAssertEqual(
            ledger.unwindJournalNotesSaved,
            Int(try XCTUnwrap(int64Value(entry["expected_unwind"]))),
            id
        )
        XCTAssertEqual(
            ledger.lastUpdatedEpochDay,
            int64Value(entry["expected_last_day"]).map(Int.init),
            id
        )
    }

    private static func assertMicroInterruptMatches(
        label: String,
        exp: [String: Any],
        dec: MicroInterruptDecision
    ) throws {
        XCTAssertEqual(
            dec.effectiveDriftIndex,
            Int(try XCTUnwrap(int64Value(exp["effective_drift_index"]))),
            label
        )
        XCTAssertEqual(
            dec.waitingRoomSeconds,
            Int(try XCTUnwrap(int64Value(exp["waiting_room_seconds"]))),
            label
        )
        XCTAssertEqual(dec.kind.rawValue, try XCTUnwrap(exp["kind"] as? String), label)
        XCTAssertEqual(
            dec.breathCadence?.inhaleSec,
            int64Value(exp["breath_inhale_sec"]).map(Int.init),
            label
        )
        XCTAssertEqual(
            dec.breathCadence?.exhaleSec,
            int64Value(exp["breath_exhale_sec"]).map(Int.init),
            label
        )
        XCTAssertEqual(dec.reflectionPromptId, exp["reflection_prompt_id"] as? String, label)
        XCTAssertEqual(dec.nextTrackedPromptId, exp["next_tracked_prompt_id"] as? String, label)
        XCTAssertEqual(dec.suggestedShelfItemId, exp["suggested_shelf_item_id"] as? String, label)
    }
}
