import Foundation
import XCTest
@testable import VipiCore

/// Loads the canonical cross-platform golden fixture `qa/protocol/me-bot-intents-v1.json` directly
/// from disk and asserts 100% deterministic parity with Kotlin `:core` across all 5 `"Me"` NLU
/// stages, multi-turn adaptation, 15-step Undo, ~1/week reflections, zero-separation immersion, and
/// **The Living Horizon (`0× / 1× / 2×`)** physics & draft isolation.
final class MeBotVectorTests: XCTestCase {
    private func loadVectors() throws -> [String: Any] {
        let repoRoot = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
        let url = repoRoot.appendingPathComponent("qa/protocol/me-bot-intents-v1.json")
        let data = try Data(contentsOf: url)
        return try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    private func loadDefaultContacts(_ root: [String: Any]) throws -> [MeBotContact] {
        let rawList = try XCTUnwrap(root["default_contacts"] as? [[String: Any]])
        return try rawList.map { item in
            MeBotContact(
                id: try XCTUnwrap(item["id"] as? String),
                displayName: try XCTUnwrap(item["display_name"] as? String),
                handle: try XCTUnwrap(item["handle"] as? String),
                trusted: try XCTUnwrap(item["trusted"] as? Bool)
            )
        }
    }

    func testCanonicalConstantsMatchEngineAndHorizonPhysics() throws {
        let root = try loadVectors()
        XCTAssertEqual(root["schema_version"] as? Int, 1)
        let c = try XCTUnwrap(root["constants"] as? [String: Any])
        XCTAssertEqual(c["tau_low_bp"] as? Int, MeBotEngine.tauLowBp)
        XCTAssertEqual(c["tau_direct_bp"] as? Int, MeBotEngine.tauDirectBp)
        XCTAssertEqual(c["margin_delta_bp"] as? Int, MeBotEngine.marginDeltaBp)
        XCTAssertEqual(c["max_aliases"] as? Int, MeBotEngine.maxAliases)
        XCTAssertEqual(c["max_frames"] as? Int, MeBotEngine.maxFrames)
        XCTAssertEqual(c["max_typos"] as? Int, MeBotEngine.maxTypos)
        XCTAssertEqual(c["max_undo_steps"] as? Int, MeBotEngine.maxUndoSteps)
        XCTAssertEqual(c["reflection_cooldown_ms"] as? Int64, MeBotEngine.reflectionCooldownMs)
        XCTAssertEqual(c["horizon_height_0x_pt"] as? Int, LivingHorizonPhysics.height0xPt)
        XCTAssertEqual(c["horizon_height_1x_calm_pt"] as? Int, LivingHorizonPhysics.height1xCalmPt)
        XCTAssertEqual(c["horizon_height_1x_live_pt"] as? Int, LivingHorizonPhysics.height1xLivePt)
        XCTAssertEqual(c["horizon_snap_detent_bp"] as? Int, LivingHorizonPhysics.snapDetentBp)
        XCTAssertEqual(
            c["horizon_reduced_motion_fade_ms"] as? Int,
            LivingHorizonPhysics.reducedMotionFadeMs
        )
        XCTAssertEqual(
            c["presence_geofence_dwell_ms"] as? Int64,
            LocalPresenceArbiter.geofenceDwellMs
        )
    }

    func testAllSingleTurnNluAndNarrativeGuardVectorsPass() throws {
        let root = try loadVectors()
        let contacts = try loadDefaultContacts(root)
        let vectors = try XCTUnwrap(root["single_turn_nlu_vectors"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(vectors.count, 28)

        for v in vectors {
            let name = try XCTUnwrap(v["name"] as? String)
            let initSharing = (v["initial_routine_sharing_enabled"] as? Bool) ?? true
            var engine = MeBotEngine(
                knownLanguage: try XCTUnwrap(v["known_language"] as? String),
                targetLanguage: try XCTUnwrap(v["target_language"] as? String),
                initialContacts: contacts,
                initialVault: MeBotVaultState(routineSharingEnabled: initSharing)
            )
            let res = engine.processInput(try XCTUnwrap(v["input"] as? String), nowMs: 1_000_000)

            XCTAssertEqual(res.intent.rawValue, v["expected_intent"] as? String, "[\(name)] intent")
            XCTAssertEqual(
                res.dialogueState.rawValue,
                v["expected_state"] as? String,
                "[\(name)] state"
            )
            XCTAssertEqual(res.tier.rawValue, v["expected_tier"] as? String, "[\(name)] tier")
            XCTAssertEqual(res.mutatedVault, v["expected_mutated"] as? Bool, "[\(name)] mutated")

            if let wk = v["expected_window_kind"] as? String {
                XCTAssertEqual(res.slots.windowKind?.rawValue, wk, "[\(name)] windowKind")
            }
            if let sm = v["expected_start_min"] as? Int {
                XCTAssertEqual(res.slots.startMin, sm, "[\(name)] startMin")
            }
            if let em = v["expected_end_min"] as? Int {
                XCTAssertEqual(res.slots.endMin, em, "[\(name)] endMin")
            }
            if let dm = v["expected_days_mask"] as? Int {
                XCTAssertEqual(res.slots.daysMask, dm, "[\(name)] daysMask")
            }
            if let dur = v["expected_duration_min"] as? Int {
                XCTAssertEqual(res.slots.durationMin, dur, "[\(name)] durationMin")
            }
            if let en = v["expected_enabled"] as? Bool {
                XCTAssertEqual(res.slots.enabled, en, "[\(name)] enabled")
            }
            if let sa = v["expected_sound_action"] as? String {
                XCTAssertEqual(res.slots.soundAction, sa, "[\(name)] soundAction")
            }
            if let cid = v["expected_contact_id"] as? String {
                XCTAssertEqual(res.slots.contactId, cid, "[\(name)] contactId")
            }
            if let ambSlot = v["expected_ambiguous_slot"] as? String {
                XCTAssertEqual(res.ambiguousSlotName, ambSlot, "[\(name)] ambiguousSlot")
            }
            if let ambContacts = v["expected_ambiguous_contacts"] as? [String] {
                XCTAssertEqual(res.slots.ambiguousContactIds, ambContacts, "[\(name)] ambContacts")
            }
            if let ambTimes = v["expected_ambiguous_times"] as? [String] {
                XCTAssertEqual(res.slots.ambiguousTimeOptions, ambTimes, "[\(name)] ambTimes")
            }
            if let disambig = v["expected_disambiguation_options"] as? [String] {
                XCTAssertEqual(
                    res.disambiguationOptions.map(\.rawValue),
                    disambig,
                    "[\(name)] disambiguationOptions"
                )
            }
            if let sid = v["expected_sheet_id"] as? String {
                XCTAssertEqual(res.sheetId, sid, "[\(name)] sheetId")
            }
            if let reqAuth = v["expected_requires_auth"] as? Bool {
                XCTAssertEqual(res.requiresExplicitAuth, reqAuth, "[\(name)] requiresAuth")
            }
            if let langCode = v["expected_language_code"] as? String {
                XCTAssertEqual(res.slots.languageCode, langCode, "[\(name)] languageCode")
            }
            if let lq = v["expected_lookup_query"] as? String {
                XCTAssertEqual(res.slots.lookupQuery, lq, "[\(name)] lookupQuery")
            }
            if let items = v["expected_checklist_items"] as? [String] {
                XCTAssertEqual(res.slots.checklistItems, items, "[\(name)] checklistItems")
            }
            if let rb = v["expected_reminder_bucket"] as? String {
                XCTAssertEqual(res.slots.reminderWhenBucket, rb, "[\(name)] reminderBucket")
            }
            if let rt = v["expected_reminder_text"] as? String {
                XCTAssertEqual(res.slots.reminderText, rt, "[\(name)] reminderText")
            }
            if let ft = v["expected_filter_tag"] as? String {
                XCTAssertEqual(res.slots.filterTag, ft, "[\(name)] filterTag")
            }
            if let tk = v["expected_typo_key"] as? String {
                XCTAssertEqual(res.correctedTypos[tk], v["expected_typo_val"] as? String, "[\(name)] typo")
            }
            if let nc = v["expected_narrative_captured"] as? Bool {
                XCTAssertEqual(res.narrativeCaptured, nc, "[\(name)] narrativeCaptured")
                XCTAssertTrue(engine.vault.routineWindows.isEmpty, "[\(name)] zero routine hijack")
            }
            if let chips = v["expected_cue_chip_kinds"] as? [String] {
                XCTAssertEqual(res.cueChips.map(\.kind.rawValue), chips, "[\(name)] cueChips")
            }
        }
    }

    func testMultiTurnAdaptationAndUndoDecayScenariosPass() throws {
        let root = try loadVectors()
        let contacts = try loadDefaultContacts(root)
        let scenarios = try XCTUnwrap(root["multi_turn_adaptation_scenarios"] as? [[String: Any]])
        XCTAssertEqual(scenarios.count, 4)

        for sc in scenarios {
            let scName = try XCTUnwrap(sc["name"] as? String)
            var engine = MeBotEngine(initialContacts: contacts)
            let steps = try XCTUnwrap(sc["steps"] as? [[String: Any]])

            for (idx, step) in steps.enumerated() {
                let label = "[\(scName)#\(idx)]"
                let nowMs = Int64(try XCTUnwrap(step["now_ms"] as? Int))
                let res: MeBotTurnResult
                if try XCTUnwrap(step["kind"] as? String) == "chip" {
                    let rawIntent = try XCTUnwrap(step["chip_intent"] as? String)
                    let intent = try XCTUnwrap(MeBotIntent(rawValue: rawIntent))
                    let patch = MeBotSlots(
                        durationMin: step["chip_duration_min"] as? Int,
                        contactId: step["chip_contact_id"] as? String
                    )
                    res = engine.handleStructuredChip(intent: intent, slotPatch: patch, nowMs: nowMs)
                } else {
                    res = engine.processInput(try XCTUnwrap(step["input"] as? String), nowMs: nowMs)
                }

                XCTAssertEqual(res.intent.rawValue, step["expected_intent"] as? String, "\(label) intent")
                XCTAssertEqual(
                    res.dialogueState.rawValue,
                    step["expected_state"] as? String,
                    "\(label) state"
                )
                if let en = step["expected_enabled"] as? Bool {
                    XCTAssertEqual(res.slots.enabled, en, "\(label) enabled")
                }
                if let mut = step["expected_mutated"] as? Bool {
                    XCTAssertEqual(res.mutatedVault, mut, "\(label) mutated")
                }
                if let ud = step["expected_undo_depth"] as? Int {
                    XCTAssertEqual(res.undoDepth, ud, "\(label) undoDepth")
                }
                if let ac = step["expected_alias_count"] as? Int {
                    XCTAssertEqual(engine.learnedAliasesSnapshot().count, ac, "\(label) aliasCount")
                }
                if let fc = step["expected_frame_count"] as? Int {
                    XCTAssertEqual(engine.inducedFramesSnapshot().count, fc, "\(label) frameCount")
                }
                if let sm = step["expected_start_min"] as? Int {
                    XCTAssertEqual(res.slots.startMin, sm, "\(label) startMin")
                }
                if let em = step["expected_end_min"] as? Int {
                    XCTAssertEqual(res.slots.endMin, em, "\(label) endMin")
                }
                if let reqAuth = step["expected_requires_auth"] as? Bool {
                    XCTAssertEqual(res.requiresExplicitAuth, reqAuth, "\(label) requiresAuth")
                }
            }
        }
    }

    func testFifteenStepUndoRingBufferBackupStripAndAtomicErasureHold() throws {
        let root = try loadVectors()
        var engine = MeBotEngine(initialContacts: try loadDefaultContacts(root))
        let langs = [
            "ja", "fr", "de", "it", "pt", "ko", "zh", "ar",
            "hi", "ru", "tr", "sw", "es", "ja", "fr", "de", "ko"
        ]
        let namesByCode: [String: String] = [
            "ja": "Japanese", "fr": "French", "de": "German", "it": "Italian",
            "pt": "Portuguese", "ko": "Korean", "zh": "Chinese", "ar": "Arabic",
            "hi": "Hindi", "ru": "Russian", "tr": "Turkish", "sw": "Swahili", "es": "Spanish"
        ]
        for (idx, code) in langs.enumerated() {
            let langName = try XCTUnwrap(namesByCode[code])
            let res = engine.processInput(
                "Switch practice language to \(langName)",
                nowMs: Int64(idx * 100)
            )
            XCTAssertEqual(res.intent, .switchPracticeLanguage)
            XCTAssertTrue(res.mutatedVault)
        }
        XCTAssertEqual(engine.undoDepth, MeBotEngine.maxUndoSteps)
        XCTAssertEqual(engine.vault.practiceLanguage, "ko")

        _ = engine.processInput("when I say shh, mean pause my routine tonight", nowMs: 9_000)
        _ = engine.processInput("quiet journal reflection by the sea", nowMs: 9_500)

        let backupIncluded = engine.exportBackupReflectionSummary(includeJournalAndReflection: true)
        XCTAssertEqual(backupIncluded["aliases"], 1)
        XCTAssertEqual(backupIncluded["journal"], 1)
        XCTAssertEqual(backupIncluded["undo"], 0)

        let backupOptOut = engine.exportBackupReflectionSummary(includeJournalAndReflection: false)
        XCTAssertEqual(backupOptOut["aliases"], 0)
        XCTAssertEqual(backupOptOut["journal"], 0)

        let u1 = engine.processInput("undo", nowMs: 10_000)
        XCTAssertTrue(u1.mutatedVault)
        XCTAssertEqual(engine.undoDepth, 14)
        XCTAssertEqual(engine.vault.practiceLanguage, "de")

        engine.clearForSignOutOrErasure()
        XCTAssertEqual(engine.undoDepth, 0)
        XCTAssertTrue(engine.learnedAliasesSnapshot().isEmpty)
        XCTAssertTrue(engine.inducedFramesSnapshot().isEmpty)
        XCTAssertTrue(engine.vault.journalEntries.isEmpty)
    }

    func testNotableWeeklyReflectionGateAndZeroSeparationImmersionPass() throws {
        let root = try loadVectors()
        let engine = MeBotEngine()
        let refVectors = try XCTUnwrap(root["notable_reflection_vectors"] as? [[String: Any]])
        for v in refVectors {
            let name = try XCTUnwrap(v["name"] as? String)
            let peerMap = (v["late_defer_by_peer"] as? [String: Int]) ?? [:]
            let lastMs = (v["last_reflection_shown_at_ms"] as? NSNumber)?.int64Value
            let suggestion = engine.evaluateNotableReflection(
                ReflectionSignals(
                    isColdReEntry: try XCTUnwrap(v["is_cold_re_entry"] as? Bool),
                    isInDowntime: try XCTUnwrap(v["is_in_downtime"] as? Bool),
                    isGuestAccount: try XCTUnwrap(v["is_guest_account"] as? Bool),
                    nowMs: try XCTUnwrap((v["now_ms"] as? NSNumber)?.int64Value),
                    lastReflectionShownAtMs: lastMs,
                    fridayLatePauseCount21d: try XCTUnwrap(v["friday_late_pause_count_21d"] as? Int),
                    lateDeferCountByPeer21d: peerMap
                )
            )
            if let expectedKind = v["expected_kind"] as? String {
                XCTAssertEqual(suggestion?.kind, expectedKind, "[\(name)] kind")
                XCTAssertEqual(
                    suggestion?.suggestedIntent.rawValue,
                    v["expected_intent"] as? String,
                    "[\(name)] intent"
                )
                if let expectedPeer = v["expected_peer_id"] as? String {
                    XCTAssertEqual(suggestion?.targetPeerId, expectedPeer, "[\(name)] peerId")
                }
            } else {
                XCTAssertNil(suggestion, "[\(name)] expected nil reflection")
            }
        }

        let imm = try XCTUnwrap(root["zero_separation_immersion_vectors"] as? [String: Any])
        let locales = try XCTUnwrap(imm["required_day1_locales"] as? [String])
        XCTAssertEqual(locales.count, 14)
        for loc in locales {
            XCTAssertTrue(MeBotImmersionRenderer.supportedDay1Locales.contains(loc))
            let immersed = MeBotImmersionRenderer.resolveChromeString(
                key: "composer",
                knownLanguage: "en",
                targetLanguage: loc,
                isHoldingToReveal: false
            )
            let revealed = MeBotImmersionRenderer.resolveChromeString(
                key: "composer",
                knownLanguage: "en",
                targetLanguage: loc,
                isHoldingToReveal: true
            )
            XCTAssertFalse(immersed.isEmpty)
            XCTAssertEqual(revealed, "Write a note or adjust Vipi…")
        }

        let sample = try XCTUnwrap(imm["literal_preservation_sample"] as? String)
        let expectedLiterals = try XCTUnwrap(imm["expected_protected_literals"] as? [String])
        XCTAssertEqual(MeBotImmersionRenderer.extractProtectedLiterals(sample), expectedLiterals)

        let cases = try XCTUnwrap(imm["chrome_render_cases"] as? [[String: Any]])
        for c in cases {
            let key = try XCTUnwrap(c["key"] as? String)
            let known = try XCTUnwrap(c["known_language"] as? String)
            let target = try XCTUnwrap(c["target_language"] as? String)
            let arg = c["literal_arg"] as? String
            XCTAssertEqual(
                MeBotImmersionRenderer.resolveChromeString(
                    key: key,
                    knownLanguage: known,
                    targetLanguage: target,
                    isHoldingToReveal: false,
                    literalArg: arg
                ),
                c["expected_immersed"] as? String
            )
            XCTAssertEqual(
                MeBotImmersionRenderer.resolveChromeString(
                    key: key,
                    knownLanguage: known,
                    targetLanguage: target,
                    isHoldingToReveal: true,
                    literalArg: arg
                ),
                c["expected_held_reveal"] as? String
            )
        }
    }

    func testLivingHorizonPhysicsOffsetPreservationTouchAxisOmnibarAndPresencePass() throws {
        let root = try loadVectors()
        let hz = try XCTUnwrap(root["living_horizon_vectors"] as? [String: Any])
        let detentCases = try XCTUnwrap(hz["scroll_and_detent_cases"] as? [[String: Any]])

        for c in detentCases {
            let name = try XCTUnwrap(c["name"] as? String)
            let signals = HorizonAmbientSignals(
                aroundPeerCount: try XCTUnwrap(c["around_peers"] as? Int),
                activeRitualWindow: try XCTUnwrap(c["active_ritual"] as? Bool),
                untriedDropCount: try XCTUnwrap(c["untried_drops"] as? Int),
                commuteDelayMinutes: try XCTUnwrap(c["commute_delay_min"] as? Int)
            )
            let reduceMotion = try XCTUnwrap(c["reduce_motion"] as? Bool)
            let base = LivingHorizonPhysics.initial(signals: signals, reduceMotion: reduceMotion)
            let snap: HorizonSnapshot
            switch try XCTUnwrap(c["action"] as? String) {
            case "initial":
                snap = base
            case "scroll":
                snap = LivingHorizonPhysics.onRiverScroll(
                    current: base,
                    newScrollOffsetPt: try XCTUnwrap(c["scroll_offset_pt"] as? Int),
                    signals: signals,
                    reduceMotion: reduceMotion
                )
            case "pull_release":
                snap = LivingHorizonPhysics.onVerticalPullRelease(
                    current: base,
                    pullDistancePt: try XCTUnwrap(c["pull_distance_pt"] as? Int),
                    flingVelocityPtPerSec: try XCTUnwrap(c["fling_velocity_pt_s"] as? Int),
                    gestureStartedAtTop: try XCTUnwrap(c["started_at_top"] as? Bool),
                    signals: signals,
                    reduceMotion: reduceMotion
                )
            default:
                XCTFail("Unknown action")
                return
            }
            XCTAssertEqual(snap.stage.rawValue, c["expected_stage"] as? String, "[\(name)] stage")
            XCTAssertEqual(snap.headerHeightPt, c["expected_height_pt"] as? Int, "[\(name)] height")
            if let calm = c["expected_calm_sky"] as? Bool {
                XCTAssertEqual(snap.calmEmptySky, calm, "[\(name)] calmSky")
            }
            if let hap = c["expected_haptic"] as? Bool {
                XCTAssertEqual(snap.emitsHapticDetentTick, hap, "[\(name)] haptic")
            }
            if let dur = c["expected_duration_ms"] as? Int {
                XCTAssertEqual(snap.transitionDurationMs, dur, "[\(name)] duration")
            }
            if let mode = c["expected_motion_mode"] as? String {
                XCTAssertEqual(snap.motionMode.rawValue, mode, "[\(name)] motionMode")
            }
        }

        let offsetCases = try XCTUnwrap(
            hz["scroll_offset_preservation_scenarios"] as? [[String: Any]]
        )
        for c in offsetCases {
            let name = try XCTUnwrap(c["name"] as? String)
            let signals = HorizonAmbientSignals(aroundPeerCount: 2)
            let start = LivingHorizonPhysics.initial(signals: signals, reduceMotion: false)
            let scrolled = LivingHorizonPhysics.onRiverScroll(
                current: start,
                newScrollOffsetPt: try XCTUnwrap(c["initial_scroll_pt"] as? Int),
                signals: signals,
                reduceMotion: false
            )
            XCTAssertEqual(scrolled.stage.rawValue, c["expected_pre_tap_stage"] as? String, name)
            let expanded = LivingHorizonPhysics.onTapOrAccessibilityToggle(
                current: scrolled,
                signals: signals,
                reduceMotion: false
            )
            XCTAssertEqual(expanded.stage.rawValue, c["expected_expanded_stage"] as? String, name)
            let collapsed = LivingHorizonPhysics.onVerticalPullRelease(
                current: expanded,
                pullDistancePt: -100,
                flingVelocityPtPerSec: -700,
                gestureStartedAtTop: true,
                signals: signals,
                reduceMotion: false
            )
            XCTAssertEqual(collapsed.stage.rawValue, c["expected_restored_stage"] as? String, name)
            XCTAssertEqual(
                collapsed.riverScrollOffsetPt,
                c["expected_restored_scroll_pt"] as? Int,
                name
            )
        }

        let axisCases = try XCTUnwrap(hz["touch_axis_cases"] as? [[String: Any]])
        for c in axisCases {
            let owner = LivingHorizonPhysics.classifyTouchAxis(
                startXPt: try XCTUnwrap(c["start_x_pt"] as? Int),
                viewportWidthPt: try XCTUnwrap(c["viewport_width_pt"] as? Int),
                dxPt: try XCTUnwrap(c["dx_pt"] as? Int),
                dyPt: try XCTUnwrap(c["dy_pt"] as? Int),
                rowSettledOffsetPt: try XCTUnwrap(c["settled_offset_pt"] as? Int),
                isRightToLeft: try XCTUnwrap(c["rtl"] as? Bool)
            )
            XCTAssertEqual(owner.rawValue, c["expected_owner"] as? String)
        }

        var draftStore = HorizonRoomDraftStore(initialActivePeerId: "maya_c")
        draftStore.updateActiveDraft("keep this between us")
        XCTAssertTrue(draftStore.selectPeer("alex"))
        XCTAssertEqual(draftStore.tetherTargetPeerId, "alex")
        XCTAssertEqual(draftStore.sendPillAvatarPeerId, "alex")
        XCTAssertEqual(draftStore.activeDraft().text, "")
        XCTAssertEqual(draftStore.savedDraftPeers(), ["maya_c"])
        draftStore.updateActiveDraft("train delayed?")
        let sent = try XCTUnwrap(draftStore.sendActiveDraft())
        XCTAssertEqual(sent.recipientPeerId, "alex")
        XCTAssertEqual(sent.text, "train delayed?")
        draftStore.selectPeer("maya_c")
        XCTAssertEqual(draftStore.activeDraft().text, "keep this between us")

        let engine = MeBotEngine(initialContacts: try loadDefaultContacts(root))
        let omnibarCases = try XCTUnwrap(hz["omnibar_routing_cases"] as? [[String: Any]])
        for c in omnibarCases {
            let decision = HorizonOmnibarRouter.route(
                rawInput: try XCTUnwrap(c["input"] as? String),
                openAtlasTapped: try XCTUnwrap(c["atlas_tapped"] as? Bool),
                meEngine: engine
            )
            XCTAssertEqual(decision.kind.rawValue, c["expected_route"] as? String)
            if let e2ee = c["expected_is_e2ee"] as? Bool {
                XCTAssertEqual(decision.isE2eeSurface, e2ee)
            }
            if let pid = c["expected_peer_id"] as? String {
                XCTAssertEqual(decision.matchedPeerId, pid)
            }
            if let mi = c["expected_me_intent"] as? String {
                XCTAssertEqual(decision.meIntent?.rawValue, mi)
            }
            if let sc = c["expected_save_chip"] as? Bool {
                XCTAssertEqual(decision.offersSaveToMeChip, sc)
            }
        }

        let routineMap: [RoutineWindowKind: RoutineWindowSpec] = [
            .downtime: RoutineWindowSpec(kind: .downtime, startMin: 1380, endMin: 420),
            .focus: RoutineWindowSpec(
                kind: .focus,
                startMin: 540,
                endMin: 1020,
                daysMask: RoutineWindowSpec.weekdaysMask
            )
        ]
        let presenceCases = try XCTUnwrap(hz["presence_arbiter_cases"] as? [[String: Any]])
        for c in presenceCases {
            let manual: PresenceManualException? = (c["manual_zone"] as? String).flatMap { rawZone in
                guard let z = HorizonPresenceZone(rawValue: rawZone),
                    let vibe = c["manual_vibe"] as? String,
                    let exp = (c["manual_expires_ms"] as? NSNumber)?.int64Value,
                    let pq = c["manual_paused_quiet"] as? Bool
                else { return nil }
                return PresenceManualException(zone: z, vibe: vibe, expiresAtMs: exp, pausedQuiet: pq)
            }
            let gf: PresenceLocalGeofenceState? = (c["geofence_zone"] as? String).flatMap { rawZone in
                guard let z = HorizonPresenceZone(rawValue: rawZone) else { return nil }
                let ent = (c["geofence_entered_ms"] as? NSNumber)?.int64Value
                return PresenceLocalGeofenceState(zone: z, enteredAtMs: ent)
            }
            let res = LocalPresenceArbiter.resolve(
                nowMs: try XCTUnwrap((c["now_ms"] as? NSNumber)?.int64Value),
                localMinuteOfDay: try XCTUnwrap(c["minute_of_day"] as? Int),
                localDayBit: try XCTUnwrap(c["day_bit"] as? Int),
                manualException: manual,
                geofence: gf,
                routineWindows: routineMap
            )
            XCTAssertEqual(res.zone.rawValue, c["expected_zone"] as? String)
            XCTAssertEqual(res.sourceTier, c["expected_tier"] as? String)
            XCTAssertEqual(res.emitsBroadcast, c["expected_emits_broadcast"] as? Bool)
            XCTAssertEqual(res.canViewLivePeerOccupancy, c["expected_can_view_peers"] as? Bool)
        }

        let schedule = LocalPresenceArbiter.buildWidgetAutoDecaySchedule(
            nowMs: 1_000_000,
            peerAroundUntilMs: [1_600_000, 3_400_000]
        )
        XCTAssertEqual(schedule, [1_000_000, 1_600_000, 1_900_000, 2_800_000, 3_400_000])
    }

    func testEdgeBranchesLruCapsConfirmLadderAndLifecycleInvariantsHold() throws {
        let root = try loadVectors()
        var engine = MeBotEngine(initialContacts: try loadDefaultContacts(root))
        engine.learnEntityNickname(nickname: "mom", contactId: "elena")

        let vip = engine.processInput("Allow mom during downtime", nowMs: 1_000)
        XCTAssertEqual(vip.intent, .setContactEtiquette)
        XCTAssertEqual(vip.slots.contactId, "elena")
        XCTAssertEqual(engine.vault.contactEtiquette["elena"], .vip)

        let muted = engine.processInput("Mute @alex for 30m", nowMs: 2_000)
        XCTAssertEqual(muted.intent, .muteContact)
        XCTAssertNotNil(engine.vault.mutedContactsUntilMs["alex"])
        let unmuted = engine.processInput("Unmute @alex", nowMs: 3_000)
        XCTAssertEqual(unmuted.intent, .muteContact)
        XCTAssertNil(engine.vault.mutedContactsUntilMs["alex"])

        let venmo = engine.processInput("Add Venmo @alex_pay", nowMs: 4_000)
        XCTAssertEqual(venmo.intent, .managePaymentHandle)
        XCTAssertEqual(engine.vault.paymentHandles["venmo"], "@alex_pay")

        XCTAssertEqual(engine.processInput("Show my profile").intent, .showProfileCard)
        XCTAssertEqual(engine.processInput("Show my invite link").intent, .shareInviteLink)
        XCTAssertEqual(engine.processInput("Export backup").intent, .exportBackup)
        XCTAssertEqual(engine.processInput("What can you do?").intent, .helpOverview)
        XCTAssertEqual(engine.processInput("What have I taught Me?").intent, .inspectLearnedMemory)
        XCTAssertEqual(engine.processInput("Reset my sound to default").intent, .manageCustomSound)

        let missingRange = engine.processInput("quiet hours", nowMs: 4_500)
        XCTAssertEqual(missingRange.dialogueState, .awaitingSlot)
        XCTAssertEqual(missingRange.ambiguousSlotName, "time_range")

        let step1Disambig = engine.processInput("quiet @alex", nowMs: 5_000)
        XCTAssertEqual(step1Disambig.dialogueState, .awaitingDisambiguation)
        _ = engine.handleStructuredChip(
            intent: .setContactEtiquette,
            slotPatch: MeBotSlots(contactId: "alex", etiquetteOverride: .quiet),
            nowMs: 5_100
        )
        let step2Confirm = engine.processInput("quiet @alex", nowMs: 5_200)
        XCTAssertEqual(step2Confirm.dialogueState, .awaitingConfirm)
        let confirmed = engine.handleStructuredChip(
            intent: .setContactEtiquette,
            slotPatch: MeBotSlots(contactId: "alex", etiquetteOverride: .quiet),
            nowMs: 5_500
        )
        XCTAssertEqual(confirmed.dialogueState, .executed)
        let step3Direct = engine.processInput("quiet @alex", nowMs: 5_800)
        XCTAssertEqual(step3Direct.dialogueState, .executed)

        for idx in 1...205 {
            _ = engine.processInput(
                "when I say shortcut\(idx), mean pause my routine tonight",
                nowMs: Int64(10_000 + idx)
            )
        }
        XCTAssertEqual(engine.learnedAliasesSnapshot().count, MeBotEngine.maxAliases)
        XCTAssertTrue(engine.forgetAlias(phrase: "shortcut205"))
        XCTAssertFalse(engine.forgetAlias(phrase: "nonexistent_alias"))

        for idx in 1...105 {
            engine.learnTypo(
                typo: "typo\(idx)",
                canonical: "quiet",
                nowMs: Int64(20_000 + idx),
                explicit: true
            )
        }
        XCTAssertEqual(engine.learnedTyposSnapshot().count, MeBotEngine.maxTypos)

        for idx in 1...105 {
            _ = engine.processInput(
                "when I say 11-7 bedframe\(idx), mean sleep 11pm to 7am",
                nowMs: Int64(30_000 + idx)
            )
        }
        XCTAssertEqual(engine.inducedFramesSnapshot().count, MeBotEngine.maxFrames)

        engine.clearForSignOutOrErasure()
        let emptyUndo = engine.processInput("undo")
        XCTAssertFalse(emptyUndo.mutatedVault)
        XCTAssertEqual(emptyUndo.dialogueState, .idle)

        let sig = HorizonAmbientSignals(aroundPeerCount: 1)
        let initial = LivingHorizonPhysics.initial(signals: sig, reduceMotion: false)
        let exp = LivingHorizonPhysics.onTapOrAccessibilityToggle(
            current: initial,
            signals: sig,
            reduceMotion: false
        )
        XCTAssertEqual(exp.stage, .expanded2x)
        XCTAssertEqual(
            LivingHorizonPhysics.onRiverScroll(
                current: exp,
                newScrollOffsetPt: 200,
                signals: sig,
                reduceMotion: false
            ),
            exp
        )
        let stayExp = LivingHorizonPhysics.onVerticalPullRelease(
            current: exp,
            pullDistancePt: -30,
            flingVelocityPtPerSec: -100,
            gestureStartedAtTop: true,
            signals: sig,
            reduceMotion: false
        )
        XCTAssertEqual(stayExp.stage, .expanded2x)
        let tapCol = LivingHorizonPhysics.onTapOrAccessibilityToggle(
            current: exp,
            signals: sig,
            reduceMotion: false
        )
        XCTAssertEqual(tapCol.stage, .resting1x)

        var drafts = HorizonRoomDraftStore(initialActivePeerId: "maya_c")
        XCTAssertEqual(drafts.toggleLens(), "bubbles")
        XCTAssertEqual(drafts.toggleLens(), "town")
        drafts.updateActiveDraft("", hasVoiceDraft: true)
        XCTAssertTrue(drafts.activeDraft().isNonEmpty)
        drafts.clearAll()
        XCTAssertNil(drafts.activePeerId)

        let exitedGf = LocalPresenceArbiter.resolve(
            nowMs: 1_000_000,
            localMinuteOfDay: 800,
            localDayBit: 1,
            manualException: nil,
            geofence: PresenceLocalGeofenceState(
                zone: .cafe,
                enteredAtMs: 100_000,
                exitedAtMs: 700_000
            ),
            routineWindows: [:]
        )
        XCTAssertEqual(exitedGf.sourceTier, "default_routine")
        XCTAssertEqual(exitedGf.zone, .home)
    }
}
