import Foundation
import VipiCore
import XCTest

/// Verifies all 98 canonical golden vectors in
/// `qa/protocol/floor0-walkie-threadflow-vectors-v1.json` (shared byte-for-byte with Android
/// `:core:test` `Floor0WalkieThreadFlowVectorsCoreTest`) plus edge/branch invariants across split
/// horizontal chat-row swipes, RTL mirroring, Walkie PTT -> Video Circle escalation & clamping,
/// Horizon audio ripples, In-Thread 3-pane rightward flow, OS pop-back guard, bubble swipe-to-reply
/// isolation, 3-row `+` sheet ordering, and account/peer erasure hygiene.
final class Floor0WalkieThreadFlowVectorTests: XCTestCase {
    private static func loadVectors() throws -> [String: BroadcastJson] {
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
            .appendingPathComponent("floor0-walkie-threadflow-vectors-v1.json")
        let rawText = try String(contentsOf: fixtureURL, encoding: .utf8)
        guard case .objVal(let root) = BroadcastJson.parse(rawText) else {
            XCTFail("Failed to parse floor0-walkie-threadflow-vectors-v1.json")
            return [:]
        }
        return root
    }

    private static func str(_ map: [String: BroadcastJson], _ key: String) throws -> String {
        try XCTUnwrap(map[key]?.strictString(), "Missing string key \(key)")
    }

    private static func optStr(_ map: [String: BroadcastJson], _ key: String) -> String? {
        guard let v = map[key], v != .null else { return nil }
        return v.strictString()
    }

    private static func int(_ map: [String: BroadcastJson], _ key: String) throws -> Int {
        try XCTUnwrap(map[key]?.strictInt(), "Missing int key \(key)")
    }

    private static func int64(_ map: [String: BroadcastJson], _ key: String) throws -> Int64 {
        try XCTUnwrap(map[key]?.strictInt64(), "Missing int64 key \(key)")
    }

    private static func optInt64(_ map: [String: BroadcastJson], _ key: String) -> Int64? {
        guard let v = map[key], v != .null else { return nil }
        return v.strictInt64()
    }

    private static func doubleVal(_ map: [String: BroadcastJson], _ key: String) throws -> Double {
        switch map[key] {
        case .doubleVal(let d):
            return d
        case .intVal(let i):
            return Double(i)
        default:
            XCTFail("Missing double key \(key)")
            return 0.0
        }
    }

    private static func bool(_ map: [String: BroadcastJson], _ key: String) throws -> Bool {
        try XCTUnwrap(map[key]?.strictBool(), "Missing bool key \(key)")
    }

    private static func optBool(_ map: [String: BroadcastJson], _ key: String) -> Bool? {
        guard let v = map[key], v != .null else { return nil }
        return v.strictBool()
    }

    private static func arr(_ map: [String: BroadcastJson], _ key: String) throws -> [BroadcastJson] {
        guard case .arrVal(let items) = map[key] else {
            XCTFail("Missing array key \(key)")
            return []
        }
        return items
    }

    private static func optArr(
        _ map: [String: BroadcastJson],
        _ key: String
    ) -> [BroadcastJson]? {
        guard let v = map[key], v != .null else { return nil }
        guard case .arrVal(let items) = v else {
            XCTFail("Expected array or null for \(key)")
            return nil
        }
        return items
    }

    private static func obj(
        _ map: [String: BroadcastJson],
        _ key: String
    ) throws -> [String: BroadcastJson] {
        guard case .objVal(let sub) = map[key] else {
            XCTFail("Missing object key \(key)")
            return [:]
        }
        return sub
    }

    func testGoldenVectorCountMeetsMinimum80AndPolicyConstantsMatchCanonicalFixture() throws {
        let root = try Self.loadVectors()
        let declaredTotal = try Self.int(root, "total_vector_count")
        XCTAssertGreaterThanOrEqual(declaredTotal, 80)

        let sections = [
            "rtl_locale_cases",
            "chat_row_swipe_cases",
            "capture_release_and_clamp_cases",
            "accessibility_and_ripple_cases",
            "system_back_pop_guard_cases",
            "thread_rightward_flow_and_bubble_cases",
            "pills_and_plus_sheet_cases",
            "session_isolation_and_erasure_cases"
        ]
        var sum = 0
        for s in sections {
            sum += try Self.arr(root, s).count
        }
        XCTAssertEqual(declaredTotal, sum)

        let c = try Self.obj(root, "constants")
        XCTAssertEqual(WalkieFlowPolicy.schemaVersion, try Self.int(c, "schema_version"))
        let expectedRtl = try Self.arr(c, "rtl_language_codes").compactMap { $0.strictString() }
        XCTAssertEqual(WalkieFlowPolicy.rtlLanguageCodes.sorted(), expectedRtl)
        XCTAssertEqual(WalkieFlowPolicy.touchSlopDp, try Self.int(c, "touch_slop_dp"))
        XCTAssertEqual(WalkieFlowPolicy.leadingEdgePopDp, try Self.int(c, "leading_edge_pop_dp"))
        XCTAssertEqual(
            WalkieFlowPolicy.horizontalDominanceRatioBp,
            try Self.int(c, "horizontal_dominance_ratio_bp")
        )
        XCTAssertEqual(
            WalkieFlowPolicy.bubbleHorizontalDominanceRatioBp,
            try Self.int(c, "bubble_horizontal_dominance_ratio_bp")
        )
        XCTAssertEqual(WalkieFlowPolicy.walkieDetentDp, try Self.int(c, "walkie_detent_dp"))
        XCTAssertEqual(
            WalkieFlowPolicy.walkieCancelHysteresisDp,
            try Self.int(c, "walkie_cancel_hysteresis_dp")
        )
        XCTAssertEqual(
            WalkieFlowPolicy.videoCircleDetentDp,
            try Self.int(c, "video_circle_detent_dp")
        )
        XCTAssertEqual(
            WalkieFlowPolicy.videoCircleCancelHysteresisDp,
            try Self.int(c, "video_circle_cancel_hysteresis_dp")
        )
        XCTAssertEqual(
            WalkieFlowPolicy.expressMaxRubberbandDp,
            try Self.int(c, "express_max_rubberband_dp")
        )
        XCTAssertEqual(
            WalkieFlowPolicy.triageRevealThresholdDp,
            try Self.int(c, "triage_reveal_threshold_dp")
        )
        XCTAssertEqual(WalkieFlowPolicy.triageTrayWidthDp, try Self.int(c, "triage_tray_width_dp"))
        XCTAssertEqual(
            WalkieFlowPolicy.triageGuestRevealThresholdDp,
            try Self.int(c, "triage_guest_reveal_threshold_dp")
        )
        XCTAssertEqual(
            WalkieFlowPolicy.triageGuestTrayWidthDp,
            try Self.int(c, "triage_guest_tray_width_dp")
        )
        XCTAssertEqual(
            WalkieFlowPolicy.walkieMinDurationMs,
            try Self.int64(c, "walkie_min_duration_ms")
        )
        XCTAssertEqual(
            WalkieFlowPolicy.walkieMaxDurationMs,
            try Self.int64(c, "walkie_max_duration_ms")
        )
        XCTAssertEqual(
            WalkieFlowPolicy.videoCircleMinDurationMs,
            try Self.int64(c, "video_circle_min_duration_ms")
        )
        XCTAssertEqual(
            WalkieFlowPolicy.videoCircleMaxDurationMs,
            try Self.int64(c, "video_circle_max_duration_ms")
        )
        XCTAssertEqual(
            WalkieFlowPolicy.videoCircleAspectRatio,
            try Self.str(c, "video_circle_aspect_ratio")
        )
        XCTAssertEqual(
            WalkieFlowPolicy.videoCircleCropMask,
            try Self.str(c, "video_circle_crop_mask")
        )
        XCTAssertEqual(
            WalkieFlowPolicy.videoCircleFramePx,
            try Self.int(c, "video_circle_frame_px")
        )
        XCTAssertEqual(
            WalkieFlowPolicy.horizonRippleMinTtlMs,
            try Self.int64(c, "horizon_ripple_min_ttl_ms")
        )
        XCTAssertEqual(
            WalkieFlowPolicy.horizonRippleMaxTtlMs,
            try Self.int64(c, "horizon_ripple_max_ttl_ms")
        )
        XCTAssertEqual(
            WalkieFlowPolicy.systemBackEdgeMaxFraction,
            try Self.doubleVal(c, "system_back_edge_max_fraction"),
            accuracy: 1e-9
        )
        XCTAssertEqual(
            WalkieFlowPolicy.systemBackEdgeRtlMinFraction,
            try Self.doubleVal(c, "system_back_edge_rtl_min_fraction"),
            accuracy: 1e-9
        )
        XCTAssertEqual(WalkieFlowPolicy.paneSwipeCommitDp, try Self.int(c, "pane_swipe_commit_dp"))
        XCTAssertEqual(
            WalkieFlowPolicy.paneFlingMinDragDp,
            try Self.int(c, "pane_fling_min_drag_dp")
        )
        XCTAssertEqual(
            WalkieFlowPolicy.paneFlingVelocityDpPerSec,
            try Self.int(c, "pane_fling_velocity_dp_per_sec")
        )
        XCTAssertEqual(WalkieFlowPolicy.bubbleReplyArmDp, try Self.int(c, "bubble_reply_arm_dp"))
        XCTAssertEqual(
            WalkieFlowPolicy.bubbleReplyDisarmDp,
            try Self.int(c, "bubble_reply_disarm_dp")
        )
        XCTAssertEqual(WalkieFlowPolicy.bubbleReplyMaxDp, try Self.int(c, "bubble_reply_max_dp"))
        XCTAssertEqual(
            WalkieFlowPolicy.bubblePaneEscapeCommitDp,
            try Self.int(c, "bubble_pane_escape_commit_dp")
        )
        XCTAssertEqual(WalkieFlowPolicy.plusSheetRowCount, try Self.int(c, "plus_sheet_row_count"))
        XCTAssertEqual(
            WalkieFlowPolicy.plusSheetMaxTilesPerRow,
            try Self.int(c, "plus_sheet_max_tiles_per_row")
        )
        XCTAssertEqual(
            WalkieFlowPolicy.plusSheetMaxTotalTiles,
            try Self.int(c, "plus_sheet_max_total_tiles")
        )
        XCTAssertEqual(
            WalkieFlowPolicy.plusSheetMaxSparkleDots,
            try Self.int(c, "plus_sheet_max_sparkle_dots")
        )
        XCTAssertEqual(WalkieFlowPolicy.motionSpringMs, try Self.int(c, "motion_spring_ms"))
        XCTAssertEqual(
            WalkieFlowPolicy.motionReducedFadeMs,
            try Self.int(c, "motion_reduced_fade_ms")
        )
    }

    func testRtlLocaleVectorsMatchCanonicalExpectations() throws {
        let root = try Self.loadVectors()
        let cases = try Self.arr(root, "rtl_locale_cases")
        XCTAssertFalse(cases.isEmpty)
        for raw in cases {
            guard case .objVal(let c) = raw else { continue }
            let name = try Self.str(c, "name")
            let tag = Self.optStr(c, "locale_tag")
            XCTAssertEqual(
                WalkieFlowPolicy.canonicalLanguageCode(tag),
                try Self.str(c, "expected_canonical_code"),
                name
            )
            XCTAssertEqual(
                WalkieFlowPolicy.isRtlLocale(tag),
                try Self.bool(c, "expected_is_rtl"),
                name
            )
        }
        XCTAssertEqual(WalkieFlowPolicy.canonicalLanguageCode(nil), "")
        XCTAssertFalse(WalkieFlowPolicy.isRtlLocale(nil))
    }

    func testChatRowSplitSwipeVectorsVerifyDirectionLockDetentsAndRtlMirroring() throws {
        let root = try Self.loadVectors()
        let cases = try Self.arr(root, "chat_row_swipe_cases")
        XCTAssertFalse(cases.isEmpty)
        for raw in cases {
            guard case .objVal(let c) = raw else { continue }
            let name = try Self.str(c, "name")
            let kind = try XCTUnwrap(ChatThreadKind(rawValue: try Self.str(c, "thread_kind")))
            let config = ChatRowSwipeConfig(
                threadId: try Self.str(c, "thread_id"),
                threadKind: kind,
                isRtl: try Self.bool(c, "is_rtl"),
                isTrusted: try Self.bool(c, "is_trusted"),
                isGuest: try Self.bool(c, "is_guest"),
                isIosPlatform: try Self.bool(c, "is_ios_platform"),
                hasPtChannelEntitlement: try Self.bool(c, "has_pt_channel_entitlement"),
                allowSystemEdgeGuard: try Self.bool(c, "allow_system_edge_guard"),
                reduceMotion: try Self.bool(c, "reduce_motion"),
                supportsCallMe: false
            )
            var state = ChatRowSwipeEngine.initialState()
            let startX = try Self.int(c, "start_x_dp")
            let rowWidth = try Self.int(c, "row_width_dp")
            for stepRaw in try Self.arr(c, "steps") {
                guard case .objVal(let step) = stepRaw else { continue }
                state = ChatRowSwipeEngine.onDragStep(
                    state: state,
                    config: config,
                    rawDxDp: try Self.int(step, "dx_dp"),
                    rawDyDp: try Self.int(step, "dy_dp"),
                    startXInRowDp: startX,
                    rowWidthDp: rowWidth
                )
            }
            XCTAssertEqual(
                state.directionLock.rawValue,
                try Self.str(c, "expected_direction_lock"),
                name
            )
            XCTAssertEqual(state.phase.rawValue, try Self.str(c, "expected_phase"), name)
            XCTAssertEqual(
                state.activeExpressMode?.rawValue,
                Self.optStr(c, "expected_active_express_mode"),
                name
            )
            XCTAssertEqual(
                state.peakExpressMode?.rawValue,
                Self.optStr(c, "expected_peak_express_mode"),
                name
            )
            XCTAssertEqual(
                state.logicalOffsetDp,
                try Self.int(c, "expected_logical_offset_dp"),
                name
            )
            XCTAssertEqual(
                state.visualTranslationXSignedDp,
                try Self.int(c, "expected_visual_x_dp"),
                name
            )
            XCTAssertEqual(
                state.isInCancelZone,
                try Self.bool(c, "expected_is_in_cancel_zone"),
                name
            )
            XCTAssertEqual(
                state.emitsDetentHaptic,
                try Self.bool(c, "expected_emits_haptic"),
                name
            )
            XCTAssertEqual(
                state.transportRail?.rawValue,
                Self.optStr(c, "expected_transport_rail"),
                name
            )
            XCTAssertEqual(
                state.maxCaptureDurationMs,
                Self.optInt64(c, "expected_max_duration_ms"),
                name
            )
            XCTAssertEqual(
                state.videoAspectRatio,
                Self.optStr(c, "expected_video_aspect_ratio"),
                name
            )
            let expectedTriage =
                try Self.arr(c, "expected_triage_actions").compactMap { $0.strictString() }
            XCTAssertEqual(
                state.availableTriageActions.map(\.rawValue),
                expectedTriage,
                name
            )
        }
    }

    func testCaptureReleaseAndDurationClampingVectorsPass() throws {
        let root = try Self.loadVectors()
        let cases = try Self.arr(root, "capture_release_and_clamp_cases")
        XCTAssertFalse(cases.isEmpty)
        for raw in cases {
            guard case .objVal(let c) = raw else { continue }
            let name = try Self.str(c, "name")
            let kind = try XCTUnwrap(ChatThreadKind(rawValue: try Self.str(c, "thread_kind")))
            let config = ChatRowSwipeConfig(
                threadId: try Self.str(c, "thread_id"),
                threadKind: kind,
                isRtl: try Self.bool(c, "is_rtl"),
                isGuest: try Self.bool(c, "is_guest"),
                isIosPlatform: try Self.bool(c, "is_ios_platform"),
                hasPtChannelEntitlement: try Self.bool(c, "has_pt_channel_entitlement"),
                captionsEnabled: try Self.bool(c, "captions_enabled"),
                captionLanguageTag: Self.optStr(c, "caption_language_tag"),
                supportsCallMe: false
            )
            var state = ChatRowSwipeEngine.initialState()
            for stepRaw in try Self.arr(c, "steps") {
                guard case .objVal(let step) = stepRaw else { continue }
                state = ChatRowSwipeEngine.onDragStep(
                    state: state,
                    config: config,
                    rawDxDp: try Self.int(step, "dx_dp"),
                    rawDyDp: try Self.int(step, "dy_dp")
                )
            }
            let release = ChatRowSwipeEngine.onGestureRelease(
                state: state,
                config: config,
                elapsedCaptureMs: try Self.int64(c, "elapsed_capture_ms"),
                captureId: "vec-\(name)",
                rawTranscriptPreview: Self.optStr(c, "transcript_preview")
            )
            XCTAssertEqual(release.kind.rawValue, try Self.str(c, "expected_release_kind"), name)
            XCTAssertEqual(
                release.settledLogicalOffsetDp,
                try Self.int(c, "expected_settled_logical_dp"),
                name
            )
            XCTAssertEqual(
                release.settledVisualOffsetXSignedDp,
                try Self.int(c, "expected_settled_visual_x_dp"),
                name
            )
            let expectedTriage =
                try Self.arr(c, "expected_revealed_triage_actions").compactMap { $0.strictString() }
            XCTAssertEqual(release.revealedTriageActions.map(\.rawValue), expectedTriage, name)

            if let expectedMode = Self.optStr(c, "expected_committed_mode") {
                let committed = try XCTUnwrap(release.committedCapture, name)
                XCTAssertEqual(committed.mode.rawValue, expectedMode, name)
                XCTAssertEqual(committed.recipientThreadId, try Self.str(c, "thread_id"), name)
                XCTAssertEqual(
                    committed.durationMs,
                    try XCTUnwrap(Self.optInt64(c, "expected_committed_duration_ms")),
                    name
                )
                XCTAssertEqual(
                    committed.transportRail?.rawValue,
                    Self.optStr(c, "expected_transport_rail"),
                    name
                )
                XCTAssertEqual(
                    committed.appGroupSoundCompatible,
                    Self.optBool(c, "expected_app_group_sound_compatible"),
                    name
                )
                XCTAssertEqual(
                    committed.captions.transcriptPreview,
                    Self.optStr(c, "expected_caption_preview"),
                    name
                )
                XCTAssertEqual(
                    committed.videoCropSpec?.aspectRatio,
                    Self.optStr(c, "expected_video_aspect_ratio"),
                    name
                )
                if committed.mode == .videoCircle {
                    XCTAssertEqual(committed.videoCropSpec?.cropMask, "circle", name)
                    XCTAssertEqual(committed.videoCropSpec?.frameDimensionPx, 360, name)
                    XCTAssertGreaterThanOrEqual(committed.durationMs, 1_000, name)
                    XCTAssertLessThanOrEqual(committed.durationMs, 15_000, name)
                } else {
                    XCTAssertGreaterThanOrEqual(committed.durationMs, 400, name)
                    XCTAssertLessThanOrEqual(committed.durationMs, 30_000, name)
                }
            } else {
                XCTAssertNil(release.committedCapture, name)
            }
        }
    }

    func testAccessibilityActionsAndHorizonRippleVectorsPass() throws {
        let root = try Self.loadVectors()
        let cases = try Self.arr(root, "accessibility_and_ripple_cases")
        XCTAssertFalse(cases.isEmpty)
        for raw in cases {
            guard case .objVal(let c) = raw else { continue }
            let name = try Self.str(c, "name")
            switch try Self.str(c, "kind") {
            case "accessibility":
                let config = ChatRowSwipeConfig(
                    threadId: "peer-a11y",
                    isTrusted: try Self.bool(c, "is_trusted"),
                    isGuest: try Self.bool(c, "is_guest"),
                    isPinned: try Self.bool(c, "is_pinned"),
                    isMuted: try Self.bool(c, "is_muted"),
                    isArchived: try Self.bool(c, "is_archived"),
                    isUnread: try Self.bool(c, "is_unread"),
                    supportsCallMe: false
                )
                let actions = ChatRowSwipeEngine.accessibilityActions(config: config)
                let expectedIds =
                    try Self.arr(c, "expected_action_ids").compactMap { $0.strictString() }
                let expectedLabels =
                    try Self.arr(c, "expected_action_labels").compactMap { $0.strictString() }
                XCTAssertEqual(actions.map(\.id), expectedIds, name)
                XCTAssertEqual(actions.map(\.label), expectedLabels, name)
            case "horizon_ripple":
                let mode = try XCTUnwrap(ExpressCaptureMode(rawValue: try Self.str(c, "mode")))
                let ripple = WalkieHorizonRippleEmitter.emit(
                    peerId: try Self.str(c, "peer_id"),
                    mode: mode,
                    startedAtMs: try Self.int64(c, "started_at_ms"),
                    requestedTtlMs: Self.optInt64(c, "requested_ttl_ms")
                )
                if try Self.bool(c, "expected_valid") {
                    let r = try XCTUnwrap(ripple, name)
                    XCTAssertFalse(r.isPersisted, name)
                    XCTAssertFalse(r.leaksContentPreview, name)
                    XCTAssertLessThanOrEqual(r.expiresAtMs, r.startedAtMs + 30_000, name)
                    XCTAssertEqual(r.expiresAtMs, Self.optInt64(c, "expected_expires_at_ms"), name)
                    XCTAssertEqual(
                        r.isActiveAt(nowMs: try Self.int64(c, "probe_active_at_ms")),
                        try Self.bool(c, "expected_active_probe"),
                        name
                    )
                    XCTAssertEqual(
                        r.isActiveAt(nowMs: try Self.int64(c, "probe_expired_at_ms")),
                        try Self.bool(c, "expected_expired_probe"),
                        name
                    )
                } else {
                    XCTAssertNil(ripple, name)
                }
            default:
                XCTFail("Unknown kind in \(name)")
            }
        }
    }

    func testSystemBackPopGuardVectorsEnforceChatOnlyPop() throws {
        let root = try Self.loadVectors()
        let cases = try Self.arr(root, "system_back_pop_guard_cases")
        XCTAssertFalse(cases.isEmpty)
        for raw in cases {
            guard case .objVal(let c) = raw else { continue }
            let name = try Self.str(c, "name")
            let pane = try XCTUnwrap(ThreadFlowPane(rawValue: try Self.str(c, "active_pane")))
            let allowed = ThreadRightwardFlowEngine.shouldAllowSystemBackPop(
                activePane: pane,
                isRtl: try Self.bool(c, "is_rtl"),
                touchStartXFraction: try Self.doubleVal(c, "touch_start_x_fraction")
            )
            XCTAssertEqual(allowed, try Self.bool(c, "expected_allow_system_back_pop"), name)
        }
        XCTAssertFalse(
            ThreadRightwardFlowEngine.shouldAllowSystemBackPop(
                activePane: .chat,
                isRtl: false,
                touchStartXFraction: .nan
            )
        )
        XCTAssertFalse(
            ThreadRightwardFlowEngine.shouldAllowSystemBackPop(
                activePane: .chat,
                isRtl: true,
                touchStartXFraction: 1.05
            )
        )
    }

    func testThreadRightwardFlowAndBubbleReplyIsolationVectorsPass() throws {
        let root = try Self.loadVectors()
        let cases = try Self.arr(root, "thread_rightward_flow_and_bubble_cases")
        XCTAssertFalse(cases.isEmpty)
        for raw in cases {
            guard case .objVal(let c) = raw else { continue }
            let name = try Self.str(c, "name")
            let pane = try XCTUnwrap(ThreadFlowPane(rawValue: try Self.str(c, "active_pane")))
            let origin =
                try XCTUnwrap(ThreadGestureOrigin(rawValue: try Self.str(c, "gesture_origin")))
            let input = ThreadGestureInput(
                activePane: pane,
                isRtl: try Self.bool(c, "is_rtl"),
                gestureOrigin: origin,
                touchStartXFraction: try Self.doubleVal(c, "touch_start_x_fraction"),
                rawDxDp: try Self.int(c, "raw_dx_dp"),
                rawDyDp: try Self.int(c, "raw_dy_dp"),
                velocityXDpPerSec: try Self.int(c, "velocity_x_dp_per_sec"),
                currentlyReplyArmed: try Self.bool(c, "currently_reply_armed"),
                reduceMotion: try Self.bool(c, "reduce_motion")
            )
            let res = ThreadRightwardFlowEngine.evaluateHorizontalGesture(input: input)
            XCTAssertEqual(res.outcome.rawValue, try Self.str(c, "expected_outcome"), name)
            XCTAssertEqual(res.targetPane.rawValue, try Self.str(c, "expected_target_pane"), name)
            XCTAssertEqual(
                res.allowsSystemBackPop,
                try Self.bool(c, "expected_allows_system_back_pop"),
                name
            )
            XCTAssertEqual(
                res.triggersBubbleReply,
                try Self.bool(c, "expected_triggers_bubble_reply"),
                name
            )
            XCTAssertEqual(
                res.bubbleReplyOffsetDp,
                try Self.int(c, "expected_bubble_reply_offset_dp"),
                name
            )
            XCTAssertEqual(
                res.transitionDurationMs,
                try Self.int(c, "expected_transition_duration_ms"),
                name
            )
            XCTAssertEqual(
                res.emitsHapticTick,
                try Self.bool(c, "expected_emits_haptic_tick"),
                name
            )
        }
    }

    func testHeaderPeekPillsAndCompactThreeRowPlusSheetVectorsPass() throws {
        let root = try Self.loadVectors()
        let cases = try Self.arr(root, "pills_and_plus_sheet_cases")
        XCTAssertFalse(cases.isEmpty)
        for raw in cases {
            guard case .objVal(let c) = raw else { continue }
            let name = try Self.str(c, "name")
            switch try Self.str(c, "kind") {
            case "pill_jump":
                let active = try XCTUnwrap(ThreadFlowPane(rawValue: try Self.str(c, "active_pane")))
                let target = try XCTUnwrap(ThreadFlowPane(rawValue: try Self.str(c, "target_pane")))
                let pills = ThreadRightwardFlowEngine.headerPeekPills(activePane: active)
                let expectedIds =
                    try Self.arr(c, "expected_pill_ids").compactMap { $0.strictString() }
                let expectedTitles =
                    try Self.arr(c, "expected_pill_titles").compactMap { $0.strictString() }
                XCTAssertEqual(pills.map(\.id), expectedIds, name)
                XCTAssertEqual(pills.map(\.title), expectedTitles, name)
                XCTAssertEqual(
                    pills.firstIndex(where: \.isActive),
                    try Self.int(c, "expected_active_index"),
                    name
                )
                let jump = ThreadRightwardFlowEngine.jumpToPill(
                    currentPane: active,
                    targetPane: target,
                    reduceMotion: try Self.bool(c, "reduce_motion")
                )
                XCTAssertEqual(jump.targetPane, target, name)
                XCTAssertEqual(
                    jump.transitionDurationMs,
                    try Self.int(c, "expected_transition_duration_ms"),
                    name
                )
                XCTAssertEqual(
                    jump.emitsHapticTick,
                    try Self.bool(c, "expected_emits_haptic_tick"),
                    name
                )
            case "plus_sheet":
                let unlocked = Self.optArr(c, "unlocked_tile_ids").map {
                    Set($0.compactMap { $0.strictString() })
                }
                let sparkles = Set(
                    try Self.arr(c, "sparkle_tile_ids").compactMap { $0.strictString() }
                )
                let sheet = ThreadRightwardFlowEngine.buildPlusSheetCatalog(
                    isTrustedThread: try Self.bool(c, "is_trusted"),
                    unlockedTileIds: unlocked,
                    newlyUnlockedSparkleTileIds: sparkles
                )
                XCTAssertEqual(sheet.isAllowed, try Self.bool(c, "expected_is_allowed"), name)
                let expectedRowIds =
                    try Self.arr(c, "expected_row_ids").compactMap { $0.strictString() }
                let expectedRowTitles =
                    try Self.arr(c, "expected_row_titles").compactMap { $0.strictString() }
                XCTAssertEqual(sheet.rows.map(\.kind.rawValue), expectedRowIds, name)
                XCTAssertEqual(sheet.rows.map(\.title), expectedRowTitles, name)
                let expectedByRow: [[String]] = try Self.arr(c, "expected_tile_ids_by_row").map {
                    guard case .arrVal(let items) = $0 else { return [] }
                    return items.compactMap { $0.strictString() }
                }
                XCTAssertEqual(sheet.rows.map { $0.tiles.map(\.id) }, expectedByRow, name)
                let actualSparkles =
                    sheet.rows.flatMap(\.tiles).filter(\.hasSparkleDot).map(\.id)
                let expectedSparkles =
                    try Self.arr(c, "expected_sparkle_tile_ids").compactMap { $0.strictString() }
                XCTAssertEqual(actualSparkles, expectedSparkles, name)
                XCTAssertEqual(sheet.totalTileCount, try Self.int(c, "expected_total_tiles"), name)
            default:
                XCTFail("Unknown kind in \(name)")
            }
        }
    }

    func testSessionIsolationRapidFireWalkieAndAccountErasureVectorsPass() throws {
        let root = try Self.loadVectors()
        let cases = try Self.arr(root, "session_isolation_and_erasure_cases")
        XCTAssertFalse(cases.isEmpty)
        for raw in cases {
            guard case .objVal(let c) = raw else { continue }
            let name = try Self.str(c, "name")
            var session = WalkieFlowSessionState()

            for opRaw in try Self.arr(c, "operations") {
                guard case .objVal(let op) = opRaw else { continue }
                try Self.applySessionOp(op: op, session: &session, caseName: name)
            }

            XCTAssertEqual(
                session.activeThreadId,
                Self.optStr(c, "expected_active_thread_id"),
                name
            )
            XCTAssertEqual(
                session.activeCapture != nil,
                try Self.bool(c, "expected_has_active_capture"),
                name
            )
            XCTAssertEqual(
                session.activeCapture?.boundThreadId,
                Self.optStr(c, "expected_active_capture_thread_id"),
                name
            )
            let expectedSavedDrafts = Set(
                try Self.arr(c, "expected_saved_draft_threads").compactMap { $0.strictString() }
            )
            XCTAssertEqual(session.savedDraftThreadIds(), expectedSavedDrafts, name)

            for dcRaw in try Self.arr(c, "expected_draft_checks") {
                guard case .objVal(let dc) = dcRaw else { continue }
                let tid = try Self.str(dc, "thread_id")
                XCTAssertEqual(
                    session.draftForThread(tid).text,
                    try Self.str(dc, "expected_text"),
                    name
                )
            }
            for pcRaw in try Self.arr(c, "expected_pane_checks") {
                guard case .objVal(let pc) = pcRaw else { continue }
                let tid = try Self.str(pc, "thread_id")
                XCTAssertEqual(
                    session.paneForThread(tid).rawValue,
                    try Self.str(pc, "expected_pane"),
                    name
                )
            }
            let activeRipples = session.activeHorizonRipples(
                nowMs: try Self.int64(c, "ripple_check_now_ms")
            )
            let expectedRipples =
                try Self.arr(c, "expected_active_ripple_peers").compactMap { $0.strictString() }
            XCTAssertEqual(activeRipples.map(\.peerId), expectedRipples, name)

            let actualCommitted = session.committedCaptures().map {
                "\($0.recipientThreadId)|\($0.mode.rawValue)|\($0.durationMs)"
            }
            var expectedCommitted: [String] = []
            for itemRaw in try Self.arr(c, "expected_committed_recipients_and_modes") {
                guard case .objVal(let item) = itemRaw else { continue }
                let rec = try Self.str(item, "recipient")
                let mode = try Self.str(item, "mode")
                let dur = try Self.int64(item, "duration_ms")
                expectedCommitted.append("\(rec)|\(mode)|\(dur)")
            }
            XCTAssertEqual(actualCommitted, expectedCommitted, name)
            XCTAssertEqual(
                session.isCompletelyClean,
                try Self.bool(c, "expected_is_completely_clean"),
                name
            )
        }
    }

    func testCallMeLeadingSwipeGoldenVectorsAndAntiAccidentInvariants() throws {
        let root = try Self.loadVectors()
        let c = try Self.obj(root, "constants")
        XCTAssertEqual(WalkieFlowPolicy.callMeTrayWidthDp, try Self.int(c, "call_me_tray_width_dp"))
        XCTAssertEqual(
            WalkieFlowPolicy.callMeRevealThresholdDp,
            try Self.int(c, "call_me_reveal_threshold_dp")
        )
        XCTAssertEqual(
            WalkieFlowPolicy.callMeWalkieDetentDp,
            try Self.int(c, "call_me_walkie_detent_dp")
        )
        XCTAssertEqual(
            WalkieFlowPolicy.callMeWalkieCancelHysteresisDp,
            try Self.int(c, "call_me_walkie_cancel_hysteresis_dp")
        )
        XCTAssertEqual(
            WalkieFlowPolicy.callMeVideoCircleDetentDp,
            try Self.int(c, "call_me_video_circle_detent_dp")
        )
        XCTAssertEqual(
            WalkieFlowPolicy.callMeVideoCircleCancelHysteresisDp,
            try Self.int(c, "call_me_video_circle_cancel_hysteresis_dp")
        )
        XCTAssertEqual(
            WalkieFlowPolicy.callMeExpressMaxRubberbandDp,
            try Self.int(c, "call_me_express_max_rubberband_dp")
        )

        let cases = try Self.arr(root, "call_me_swipe_cases")
        XCTAssertFalse(cases.isEmpty)
        for raw in cases {
            guard case .objVal(let item) = raw else { continue }
            let name = try Self.str(item, "name")
            let kind = try XCTUnwrap(ChatThreadKind(rawValue: try Self.str(item, "thread_kind")))
            let cfg = ChatRowSwipeConfig(
                threadId: try Self.str(item, "thread_id"),
                threadKind: kind,
                isRtl: try Self.bool(item, "is_rtl"),
                isTrusted: try Self.bool(item, "is_trusted"),
                isGuest: try Self.bool(item, "is_guest"),
                supportsCallMe: try Self.bool(item, "supports_call_me")
            )
            var state = ChatRowSwipeEngine.initialState()
            for stepRaw in try Self.arr(item, "steps") {
                guard case .objVal(let step) = stepRaw else { continue }
                state = ChatRowSwipeEngine.onDragStep(
                    state: state,
                    config: cfg,
                    rawDxDp: try Self.int(step, "dx_dp"),
                    rawDyDp: try Self.int(step, "dy_dp")
                )
            }
            XCTAssertEqual(state.phase.rawValue, try Self.str(item, "expected_phase"), name)
            let outcome = ChatRowSwipeEngine.onGestureRelease(
                state: state,
                config: cfg,
                elapsedCaptureMs: try Self.int64(item, "elapsed_capture_ms")
            )
            XCTAssertEqual(outcome.kind.rawValue, try Self.str(item, "expected_release_kind"), name)
            XCTAssertEqual(
                outcome.settledLogicalOffsetDp,
                try Self.int(item, "expected_settled_logical_dp"),
                name
            )
            XCTAssertEqual(
                outcome.settledVisualOffsetXSignedDp,
                try Self.int(item, "expected_settled_visual_dp"),
                name
            )
        }

        let directActions = ChatRowSwipeEngine.accessibilityActions(
            config: ChatRowSwipeConfig(threadId: "peer-maya", threadKind: .direct)
        )
        XCTAssertEqual(directActions.first?.id, "call_me")
        XCTAssertEqual(directActions.first?.label, "Call me")

        let groupActions = ChatRowSwipeEngine.accessibilityActions(
            config: ChatRowSwipeConfig(
                threadId: "group-kyoto",
                threadKind: .group,
                supportsCallMe: true
            )
        )
        XCTAssertFalse(groupActions.contains(where: { $0.id == "call_me" }))

        let untrustedActions = ChatRowSwipeEngine.accessibilityActions(
            config: ChatRowSwipeConfig(
                threadId: "peer-stranger",
                threadKind: .direct,
                isTrusted: false,
                supportsCallMe: true
            )
        )
        XCTAssertFalse(untrustedActions.contains(where: { $0.id == "call_me" }))

        let guestActions = ChatRowSwipeEngine.accessibilityActions(
            config: ChatRowSwipeConfig(
                threadId: "peer-guest",
                threadKind: .direct,
                isGuest: true,
                supportsCallMe: true
            )
        )
        XCTAssertFalse(guestActions.contains(where: { $0.id == "call_me" }))
    }

    private static func applySessionOp(
        op: [String: BroadcastJson],
        session: inout WalkieFlowSessionState,
        caseName: String
    ) throws {
        switch try str(op, "op") {
        case "set_draft":
            session.updateDraft(
                threadId: try str(op, "thread_id"),
                text: try str(op, "text"),
                replyToMessageId: optStr(op, "reply_to_id"),
                spoilerArmed: try bool(op, "spoiler_armed"),
                nowMs: try int64(op, "now_ms")
            )
        case "set_pane":
            let pane = try XCTUnwrap(ThreadFlowPane(rawValue: try str(op, "pane")))
            session.setPaneForThread(try str(op, "thread_id"), pane: pane)
        case "start_capture":
            let kind = try XCTUnwrap(ChatThreadKind(rawValue: try str(op, "thread_kind")))
            let mode = try XCTUnwrap(ExpressCaptureMode(rawValue: try str(op, "mode")))
            let policy =
                try XCTUnwrap(PreemptCapturePolicy(rawValue: try str(op, "preempt_policy")))
            let cfg = ChatRowSwipeConfig(
                threadId: try str(op, "thread_id"),
                threadKind: kind,
                isTrusted: try bool(op, "is_trusted"),
                isGuest: try bool(op, "is_guest")
            )
            _ = session.startCapture(
                config: cfg,
                mode: mode,
                nowMs: try int64(op, "now_ms"),
                preemptPolicy: policy
            )
        case "update_transcript":
            XCTAssertTrue(
                session.updateLiveTranscript(
                    expectedThreadId: try str(op, "expected_thread_id"),
                    rawTranscript: try str(op, "transcript")
                ),
                caseName
            )
        case "escalate_video":
            XCTAssertTrue(
                session.escalateActiveToVideoCircle(
                    expectedThreadId: try str(op, "expected_thread_id"),
                    nowMs: try int64(op, "now_ms")
                ),
                caseName
            )
        case "commit_capture":
            let res = session.commitActiveCapture(
                expectedThreadId: optStr(op, "expected_thread_id"),
                nowMs: try int64(op, "now_ms")
            )
            XCTAssertEqual(res.status.rawValue, try str(op, "expected_status"), caseName)
            XCTAssertEqual(
                res.committedCapture?.recipientThreadId,
                optStr(op, "expected_recipient_id"),
                caseName
            )
            XCTAssertEqual(
                res.committedCapture?.durationMs,
                optInt64(op, "expected_duration_ms"),
                caseName
            )
        case "switch_thread":
            let policy =
                try XCTUnwrap(ThreadSwitchCapturePolicy(rawValue: try str(op, "switch_policy")))
            session.switchThread(
                newThreadId: optStr(op, "new_thread_id"),
                nowMs: try int64(op, "now_ms"),
                capturePolicy: policy
            )
        case "record_peer_ripple":
            let mode = try XCTUnwrap(ExpressCaptureMode(rawValue: try str(op, "mode")))
            let ripple = session.recordPeerHorizonRipple(
                peerId: try str(op, "peer_id"),
                mode: mode,
                startedAtMs: try int64(op, "started_at_ms"),
                requestedTtlMs: optInt64(op, "ttl_ms")
            )
            XCTAssertNotNil(ripple, caseName)
        case "erase_thread":
            session.eraseThread(try str(op, "thread_id"))
        case "wipe_account":
            session.wipeForAccountDeletion()
        default:
            XCTFail("Unknown op in \(caseName)")
        }
    }
}
