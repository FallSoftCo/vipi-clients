package co.fallsoft.vipi.walkieflow

import co.fallsoft.vipi.broadcasts.BroadcastJson
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies all 98 canonical golden vectors in
 * `qa/protocol/floor0-walkie-threadflow-vectors-v1.json` (shared byte-for-byte with Swift 6
 * `Floor0WalkieThreadFlowVectorTests`) plus additional branch invariants across split horizontal
 * chat-row swipes, RTL mirroring, Walkie PTT -> Video Circle escalation & clamping, Horizon audio
 * ripples, In-Thread 3-pane rightward flow, OS pop-back guard, bubble swipe-to-reply isolation,
 * 3-row `+` sheet ordering, and account/peer erasure hygiene.
 */
class Floor0WalkieThreadFlowVectorsCoreTest {
    private val root: BroadcastJson.ObjVal by lazy {
        val candidates =
            listOf(
                File("../../qa/protocol/floor0-walkie-threadflow-vectors-v1.json"),
                File("../qa/protocol/floor0-walkie-threadflow-vectors-v1.json"),
                File("qa/protocol/floor0-walkie-threadflow-vectors-v1.json"),
            )
        val file =
            candidates.firstOrNull { it.isFile }
                ?: error("Missing floor0-walkie-threadflow-vectors-v1.json")
        requireNotNull(BroadcastJson.parse(file.readText(Charsets.UTF_8)) as? BroadcastJson.ObjVal)
    }

    private fun BroadcastJson.ObjVal.str(k: String): String =
        requireNotNull(entries[k]?.strictString()) { "Missing string key $k" }

    private fun BroadcastJson.ObjVal.optStr(k: String): String? =
        when (val v = entries[k]) {
            null,
            BroadcastJson.Null -> null
            else -> requireNotNull(v.strictString())
        }

    private fun BroadcastJson.ObjVal.int(k: String): Int =
        requireNotNull(entries[k]?.strictInt()) { "Missing int key $k" }

    private fun BroadcastJson.ObjVal.long(k: String): Long =
        requireNotNull(entries[k]?.strictLong()) { "Missing long key $k" }

    private fun BroadcastJson.ObjVal.optLong(k: String): Long? =
        when (val v = entries[k]) {
            null,
            BroadcastJson.Null -> null
            else -> requireNotNull(v.strictLong())
        }

    private fun BroadcastJson.ObjVal.doubleVal(k: String): Double =
        when (val v = entries[k]) {
            is BroadcastJson.DoubleVal -> v.value
            is BroadcastJson.IntVal -> v.value.toDouble()
            else -> error("Missing double key $k")
        }

    private fun BroadcastJson.ObjVal.bool(k: String): Boolean =
        requireNotNull(entries[k]?.strictBool()) { "Missing bool key $k" }

    private fun BroadcastJson.ObjVal.optBool(k: String): Boolean? =
        when (val v = entries[k]) {
            null,
            BroadcastJson.Null -> null
            else -> requireNotNull(v.strictBool())
        }

    private fun BroadcastJson.ObjVal.arr(k: String): List<BroadcastJson> =
        (entries[k] as BroadcastJson.ArrVal).items

    private fun BroadcastJson.ObjVal.optArr(k: String): List<BroadcastJson>? =
        when (val v = entries[k]) {
            null,
            BroadcastJson.Null -> null
            is BroadcastJson.ArrVal -> v.items
            else -> error("Expected array or null for $k")
        }

    private fun BroadcastJson.ObjVal.obj(k: String): BroadcastJson.ObjVal =
        entries[k] as BroadcastJson.ObjVal

    @Test
    fun goldenVectorCountMeetsMinimum80AndPolicyConstantsMatchCanonicalFixture() {
        val declaredTotal = root.int("total_vector_count")
        assertTrue("Expected >= 80 vectors, got $declaredTotal", declaredTotal >= 80)
        val sections =
            listOf(
                "rtl_locale_cases",
                "chat_row_swipe_cases",
                "capture_release_and_clamp_cases",
                "accessibility_and_ripple_cases",
                "system_back_pop_guard_cases",
                "thread_rightward_flow_and_bubble_cases",
                "pills_and_plus_sheet_cases",
                "session_isolation_and_erasure_cases",
            )
        assertEquals(declaredTotal, sections.sumOf { root.arr(it).size })

        val c = root.obj("constants")
        assertEquals(WalkieFlowPolicy.SCHEMA_VERSION, c.int("schema_version"))
        assertEquals(
            WalkieFlowPolicy.RTL_LANGUAGE_CODES.sorted(),
            c.arr("rtl_language_codes").map { requireNotNull(it.strictString()) },
        )
        assertEquals(WalkieFlowPolicy.TOUCH_SLOP_DP, c.int("touch_slop_dp"))
        assertEquals(WalkieFlowPolicy.LEADING_EDGE_POP_DP, c.int("leading_edge_pop_dp"))
        assertEquals(
            WalkieFlowPolicy.HORIZONTAL_DOMINANCE_RATIO_BP,
            c.int("horizontal_dominance_ratio_bp"),
        )
        assertEquals(
            WalkieFlowPolicy.BUBBLE_HORIZONTAL_DOMINANCE_RATIO_BP,
            c.int("bubble_horizontal_dominance_ratio_bp"),
        )
        assertEquals(WalkieFlowPolicy.WALKIE_DETENT_DP, c.int("walkie_detent_dp"))
        assertEquals(
            WalkieFlowPolicy.WALKIE_CANCEL_HYSTERESIS_DP,
            c.int("walkie_cancel_hysteresis_dp"),
        )
        assertEquals(WalkieFlowPolicy.VIDEO_CIRCLE_DETENT_DP, c.int("video_circle_detent_dp"))
        assertEquals(
            WalkieFlowPolicy.VIDEO_CIRCLE_CANCEL_HYSTERESIS_DP,
            c.int("video_circle_cancel_hysteresis_dp"),
        )
        assertEquals(WalkieFlowPolicy.EXPRESS_MAX_RUBBERBAND_DP, c.int("express_max_rubberband_dp"))
        assertEquals(
            WalkieFlowPolicy.TRIAGE_REVEAL_THRESHOLD_DP,
            c.int("triage_reveal_threshold_dp"),
        )
        assertEquals(WalkieFlowPolicy.TRIAGE_TRAY_WIDTH_DP, c.int("triage_tray_width_dp"))
        assertEquals(
            WalkieFlowPolicy.TRIAGE_GUEST_REVEAL_THRESHOLD_DP,
            c.int("triage_guest_reveal_threshold_dp"),
        )
        assertEquals(
            WalkieFlowPolicy.TRIAGE_GUEST_TRAY_WIDTH_DP,
            c.int("triage_guest_tray_width_dp"),
        )
        assertEquals(WalkieFlowPolicy.WALKIE_MIN_DURATION_MS, c.long("walkie_min_duration_ms"))
        assertEquals(WalkieFlowPolicy.WALKIE_MAX_DURATION_MS, c.long("walkie_max_duration_ms"))
        assertEquals(
            WalkieFlowPolicy.VIDEO_CIRCLE_MIN_DURATION_MS,
            c.long("video_circle_min_duration_ms"),
        )
        assertEquals(
            WalkieFlowPolicy.VIDEO_CIRCLE_MAX_DURATION_MS,
            c.long("video_circle_max_duration_ms"),
        )
        assertEquals(
            WalkieFlowPolicy.VIDEO_CIRCLE_ASPECT_RATIO,
            c.str("video_circle_aspect_ratio"),
        )
        assertEquals(WalkieFlowPolicy.VIDEO_CIRCLE_CROP_MASK, c.str("video_circle_crop_mask"))
        assertEquals(WalkieFlowPolicy.VIDEO_CIRCLE_FRAME_PX, c.int("video_circle_frame_px"))
        assertEquals(
            WalkieFlowPolicy.HORIZON_RIPPLE_MIN_TTL_MS,
            c.long("horizon_ripple_min_ttl_ms"),
        )
        assertEquals(
            WalkieFlowPolicy.HORIZON_RIPPLE_MAX_TTL_MS,
            c.long("horizon_ripple_max_ttl_ms"),
        )
        assertEquals(
            WalkieFlowPolicy.SYSTEM_BACK_EDGE_MAX_FRACTION,
            c.doubleVal("system_back_edge_max_fraction"),
            1e-9,
        )
        assertEquals(
            WalkieFlowPolicy.SYSTEM_BACK_EDGE_RTL_MIN_FRACTION,
            c.doubleVal("system_back_edge_rtl_min_fraction"),
            1e-9,
        )
        assertEquals(WalkieFlowPolicy.PANE_SWIPE_COMMIT_DP, c.int("pane_swipe_commit_dp"))
        assertEquals(WalkieFlowPolicy.PANE_FLING_MIN_DRAG_DP, c.int("pane_fling_min_drag_dp"))
        assertEquals(
            WalkieFlowPolicy.PANE_FLING_VELOCITY_DP_PER_SEC,
            c.int("pane_fling_velocity_dp_per_sec"),
        )
        assertEquals(WalkieFlowPolicy.BUBBLE_REPLY_ARM_DP, c.int("bubble_reply_arm_dp"))
        assertEquals(WalkieFlowPolicy.BUBBLE_REPLY_DISARM_DP, c.int("bubble_reply_disarm_dp"))
        assertEquals(WalkieFlowPolicy.BUBBLE_REPLY_MAX_DP, c.int("bubble_reply_max_dp"))
        assertEquals(
            WalkieFlowPolicy.BUBBLE_PANE_ESCAPE_COMMIT_DP,
            c.int("bubble_pane_escape_commit_dp"),
        )
        assertEquals(WalkieFlowPolicy.PLUS_SHEET_ROW_COUNT, c.int("plus_sheet_row_count"))
        assertEquals(
            WalkieFlowPolicy.PLUS_SHEET_MAX_TILES_PER_ROW,
            c.int("plus_sheet_max_tiles_per_row"),
        )
        assertEquals(
            WalkieFlowPolicy.PLUS_SHEET_MAX_TOTAL_TILES,
            c.int("plus_sheet_max_total_tiles"),
        )
        assertEquals(
            WalkieFlowPolicy.PLUS_SHEET_MAX_SPARKLE_DOTS,
            c.int("plus_sheet_max_sparkle_dots"),
        )
        assertEquals(WalkieFlowPolicy.MOTION_SPRING_MS, c.int("motion_spring_ms"))
        assertEquals(WalkieFlowPolicy.MOTION_REDUCED_FADE_MS, c.int("motion_reduced_fade_ms"))
    }

    @Test
    fun rtlLocaleVectorsMatchCanonicalExpectations() {
        val cases = root.arr("rtl_locale_cases")
        assertTrue(cases.isNotEmpty())
        for (raw in cases) {
            val c = raw as BroadcastJson.ObjVal
            val name = c.str("name")
            val tag = c.optStr("locale_tag")
            assertEquals(
                name,
                c.str("expected_canonical_code"),
                WalkieFlowPolicy.canonicalLanguageCode(tag),
            )
            assertEquals(name, c.bool("expected_is_rtl"), WalkieFlowPolicy.isRtlLocale(tag))
        }
        assertEquals("", WalkieFlowPolicy.canonicalLanguageCode(null))
        assertFalse(WalkieFlowPolicy.isRtlLocale(null))
    }

    @Test
    fun chatRowSplitSwipeVectorsVerifyDirectionLockDetentsAndRtlMirroring() {
        val cases = root.arr("chat_row_swipe_cases")
        assertTrue(cases.isNotEmpty())
        for (raw in cases) {
            val c = raw as BroadcastJson.ObjVal
            val name = c.str("name")
            val config =
                ChatRowSwipeConfig(
                    threadId = c.str("thread_id"),
                    threadKind = requireNotNull(ChatThreadKind.fromWire(c.str("thread_kind"))),
                    isRtl = c.bool("is_rtl"),
                    isTrusted = c.bool("is_trusted"),
                    isGuest = c.bool("is_guest"),
                    isIosPlatform = c.bool("is_ios_platform"),
                    hasPtChannelEntitlement = c.bool("has_pt_channel_entitlement"),
                    allowSystemEdgeGuard = c.bool("allow_system_edge_guard"),
                    reduceMotion = c.bool("reduce_motion"),
                    supportsCallMe = false,
                )
            var state = ChatRowSwipeEngine.initialState()
            val startX = c.int("start_x_dp")
            val rowWidth = c.int("row_width_dp")
            for (stepRaw in c.arr("steps")) {
                val step = stepRaw as BroadcastJson.ObjVal
                state =
                    ChatRowSwipeEngine.onDragStep(
                        state = state,
                        config = config,
                        rawDxDp = step.int("dx_dp"),
                        rawDyDp = step.int("dy_dp"),
                        startXInRowDp = startX,
                        rowWidthDp = rowWidth,
                    )
            }
            assertEquals(name, c.str("expected_direction_lock"), state.directionLock.wire)
            assertEquals(name, c.str("expected_phase"), state.phase.wire)
            assertEquals(
                name,
                c.optStr("expected_active_express_mode"),
                state.activeExpressMode?.wire,
            )
            assertEquals(name, c.optStr("expected_peak_express_mode"), state.peakExpressMode?.wire)
            assertEquals(name, c.int("expected_logical_offset_dp"), state.logicalOffsetDp)
            assertEquals(name, c.int("expected_visual_x_dp"), state.visualTranslationXSignedDp)
            assertEquals(name, c.bool("expected_is_in_cancel_zone"), state.isInCancelZone)
            assertEquals(name, c.bool("expected_emits_haptic"), state.emitsDetentHaptic)
            assertEquals(name, c.optStr("expected_transport_rail"), state.transportRail?.wire)
            assertEquals(name, c.optLong("expected_max_duration_ms"), state.maxCaptureDurationMs)
            assertEquals(name, c.optStr("expected_video_aspect_ratio"), state.videoAspectRatio)
            assertEquals(
                name,
                c.arr("expected_triage_actions").map { requireNotNull(it.strictString()) },
                state.availableTriageActions.map { it.wire },
            )
        }
    }

    @Test
    fun captureReleaseAndDurationClampingVectorsPass() {
        val cases = root.arr("capture_release_and_clamp_cases")
        assertTrue(cases.isNotEmpty())
        for (raw in cases) {
            val c = raw as BroadcastJson.ObjVal
            val name = c.str("name")
            val config =
                ChatRowSwipeConfig(
                    threadId = c.str("thread_id"),
                    threadKind = requireNotNull(ChatThreadKind.fromWire(c.str("thread_kind"))),
                    isRtl = c.bool("is_rtl"),
                    isGuest = c.bool("is_guest"),
                    isIosPlatform = c.bool("is_ios_platform"),
                    hasPtChannelEntitlement = c.bool("has_pt_channel_entitlement"),
                    captionsEnabled = c.bool("captions_enabled"),
                    captionLanguageTag = c.optStr("caption_language_tag"),
                    supportsCallMe = false,
                )
            var state = ChatRowSwipeEngine.initialState()
            for (stepRaw in c.arr("steps")) {
                val step = stepRaw as BroadcastJson.ObjVal
                state =
                    ChatRowSwipeEngine.onDragStep(
                        state = state,
                        config = config,
                        rawDxDp = step.int("dx_dp"),
                        rawDyDp = step.int("dy_dp"),
                    )
            }
            val release =
                ChatRowSwipeEngine.onGestureRelease(
                    state = state,
                    config = config,
                    elapsedCaptureMs = c.long("elapsed_capture_ms"),
                    captureId = "vec-$name",
                    rawTranscriptPreview = c.optStr("transcript_preview"),
                )
            assertEquals(name, c.str("expected_release_kind"), release.kind.wire)
            assertEquals(name, c.int("expected_settled_logical_dp"), release.settledLogicalOffsetDp)
            assertEquals(
                name,
                c.int("expected_settled_visual_x_dp"),
                release.settledVisualOffsetXSignedDp,
            )
            assertEquals(
                name,
                c.arr("expected_revealed_triage_actions").map { requireNotNull(it.strictString()) },
                release.revealedTriageActions.map { it.wire },
            )
            val expectedMode = c.optStr("expected_committed_mode")
            if (expectedMode == null) {
                assertNull(name, release.committedCapture)
            } else {
                val committed =
                    requireNotNull(release.committedCapture) { "Missing capture on $name" }
                assertEquals(name, expectedMode, committed.mode.wire)
                assertEquals(name, c.str("thread_id"), committed.recipientThreadId)
                assertEquals(
                    name,
                    requireNotNull(c.optLong("expected_committed_duration_ms")),
                    committed.durationMs,
                )
                assertEquals(
                    name,
                    c.optStr("expected_transport_rail"),
                    committed.transportRail?.wire,
                )
                assertEquals(
                    name,
                    c.optBool("expected_app_group_sound_compatible"),
                    committed.appGroupSoundCompatible,
                )
                assertEquals(
                    name,
                    c.optStr("expected_caption_preview"),
                    committed.captions.transcriptPreview,
                )
                assertEquals(
                    name,
                    c.optStr("expected_video_aspect_ratio"),
                    committed.videoCropSpec?.aspectRatio,
                )
                if (committed.mode == ExpressCaptureMode.VIDEO_CIRCLE) {
                    assertEquals(name, "circle", committed.videoCropSpec?.cropMask)
                    assertEquals(name, 360, committed.videoCropSpec?.frameDimensionPx)
                    assertTrue(name, committed.durationMs in 1_000L..15_000L)
                } else {
                    assertTrue(name, committed.durationMs in 400L..30_000L)
                }
            }
        }
    }

    @Test
    fun accessibilityActionsAndHorizonRippleVectorsPass() {
        val cases = root.arr("accessibility_and_ripple_cases")
        assertTrue(cases.isNotEmpty())
        for (raw in cases) {
            val c = raw as BroadcastJson.ObjVal
            val name = c.str("name")
            when (c.str("kind")) {
                "accessibility" -> {
                    val config =
                        ChatRowSwipeConfig(
                            threadId = "peer-a11y",
                            isTrusted = c.bool("is_trusted"),
                            isGuest = c.bool("is_guest"),
                            isPinned = c.bool("is_pinned"),
                            isMuted = c.bool("is_muted"),
                            isArchived = c.bool("is_archived"),
                            isUnread = c.bool("is_unread"),
                            supportsCallMe = false,
                        )
                    val actions = ChatRowSwipeEngine.accessibilityActions(config)
                    assertEquals(
                        name,
                        c.arr("expected_action_ids").map { requireNotNull(it.strictString()) },
                        actions.map { it.id },
                    )
                    assertEquals(
                        name,
                        c.arr("expected_action_labels").map { requireNotNull(it.strictString()) },
                        actions.map { it.label },
                    )
                }
                "horizon_ripple" -> {
                    val ripple =
                        WalkieHorizonRippleEmitter.emit(
                            peerId = c.str("peer_id"),
                            mode = requireNotNull(ExpressCaptureMode.fromWire(c.str("mode"))),
                            startedAtMs = c.long("started_at_ms"),
                            requestedTtlMs = c.optLong("requested_ttl_ms"),
                        )
                    if (!c.bool("expected_valid")) {
                        assertNull(name, ripple)
                    } else {
                        val r = requireNotNull(ripple) { "Expected valid ripple for $name" }
                        assertFalse(name, r.isPersisted)
                        assertFalse(name, r.leaksContentPreview)
                        assertTrue(name, r.expiresAtMs <= r.startedAtMs + 30_000L)
                        assertEquals(name, c.optLong("expected_expires_at_ms"), r.expiresAtMs)
                        assertEquals(
                            name,
                            c.bool("expected_active_probe"),
                            r.isActiveAt(c.long("probe_active_at_ms")),
                        )
                        assertEquals(
                            name,
                            c.bool("expected_expired_probe"),
                            r.isActiveAt(c.long("probe_expired_at_ms")),
                        )
                    }
                }
                else -> error("Unknown kind in $name")
            }
        }
    }

    @Test
    fun systemBackPopGuardVectorsEnforceChatOnlyPop() {
        val cases = root.arr("system_back_pop_guard_cases")
        assertTrue(cases.isNotEmpty())
        for (raw in cases) {
            val c = raw as BroadcastJson.ObjVal
            val name = c.str("name")
            val pane = requireNotNull(ThreadFlowPane.fromWire(c.str("active_pane")))
            val allowed =
                ThreadRightwardFlowEngine.shouldAllowSystemBackPop(
                    activePane = pane,
                    isRtl = c.bool("is_rtl"),
                    touchStartXFraction = c.doubleVal("touch_start_x_fraction"),
                )
            assertEquals(name, c.bool("expected_allow_system_back_pop"), allowed)
        }
        assertFalse(
            ThreadRightwardFlowEngine.shouldAllowSystemBackPop(
                ThreadFlowPane.CHAT,
                isRtl = false,
                touchStartXFraction = Double.NaN,
            )
        )
        assertFalse(
            ThreadRightwardFlowEngine.shouldAllowSystemBackPop(
                ThreadFlowPane.CHAT,
                isRtl = true,
                touchStartXFraction = 1.05,
            )
        )
    }

    @Test
    fun threadRightwardFlowAndBubbleReplyIsolationVectorsPass() {
        val cases = root.arr("thread_rightward_flow_and_bubble_cases")
        assertTrue(cases.isNotEmpty())
        for (raw in cases) {
            val c = raw as BroadcastJson.ObjVal
            val name = c.str("name")
            val input =
                ThreadGestureInput(
                    activePane = requireNotNull(ThreadFlowPane.fromWire(c.str("active_pane"))),
                    isRtl = c.bool("is_rtl"),
                    gestureOrigin =
                        requireNotNull(ThreadGestureOrigin.fromWire(c.str("gesture_origin"))),
                    touchStartXFraction = c.doubleVal("touch_start_x_fraction"),
                    rawDxDp = c.int("raw_dx_dp"),
                    rawDyDp = c.int("raw_dy_dp"),
                    velocityXDpPerSec = c.int("velocity_x_dp_per_sec"),
                    currentlyReplyArmed = c.bool("currently_reply_armed"),
                    reduceMotion = c.bool("reduce_motion"),
                )
            val res = ThreadRightwardFlowEngine.evaluateHorizontalGesture(input)
            assertEquals(name, c.str("expected_outcome"), res.outcome.wire)
            assertEquals(name, c.str("expected_target_pane"), res.targetPane.wire)
            assertEquals(name, c.bool("expected_allows_system_back_pop"), res.allowsSystemBackPop)
            assertEquals(name, c.bool("expected_triggers_bubble_reply"), res.triggersBubbleReply)
            assertEquals(name, c.int("expected_bubble_reply_offset_dp"), res.bubbleReplyOffsetDp)
            assertEquals(
                name,
                c.int("expected_transition_duration_ms"),
                res.transitionDurationMs,
            )
            assertEquals(name, c.bool("expected_emits_haptic_tick"), res.emitsHapticTick)
        }
    }

    @Test
    fun headerPeekPillsAndCompactThreeRowPlusSheetVectorsPass() {
        val cases = root.arr("pills_and_plus_sheet_cases")
        assertTrue(cases.isNotEmpty())
        for (raw in cases) {
            val c = raw as BroadcastJson.ObjVal
            val name = c.str("name")
            when (c.str("kind")) {
                "pill_jump" -> {
                    val active = requireNotNull(ThreadFlowPane.fromWire(c.str("active_pane")))
                    val target = requireNotNull(ThreadFlowPane.fromWire(c.str("target_pane")))
                    val pills = ThreadRightwardFlowEngine.headerPeekPills(active)
                    assertEquals(
                        name,
                        c.arr("expected_pill_ids").map { requireNotNull(it.strictString()) },
                        pills.map { it.id },
                    )
                    assertEquals(
                        name,
                        c.arr("expected_pill_titles").map { requireNotNull(it.strictString()) },
                        pills.map { it.title },
                    )
                    assertEquals(
                        name,
                        c.int("expected_active_index"),
                        pills.indexOfFirst { it.isActive },
                    )
                    val jump =
                        ThreadRightwardFlowEngine.jumpToPill(
                            currentPane = active,
                            targetPane = target,
                            reduceMotion = c.bool("reduce_motion"),
                        )
                    assertEquals(name, target, jump.targetPane)
                    assertEquals(
                        name,
                        c.int("expected_transition_duration_ms"),
                        jump.transitionDurationMs,
                    )
                    assertEquals(name, c.bool("expected_emits_haptic_tick"), jump.emitsHapticTick)
                }
                "plus_sheet" -> {
                    val unlocked =
                        c.optArr("unlocked_tile_ids")?.mapTo(LinkedHashSet()) {
                            requireNotNull(it.strictString())
                        }
                    val sparkles =
                        c.arr("sparkle_tile_ids").mapTo(LinkedHashSet()) {
                            requireNotNull(it.strictString())
                        }
                    val sheet =
                        ThreadRightwardFlowEngine.buildPlusSheetCatalog(
                            isTrustedThread = c.bool("is_trusted"),
                            unlockedTileIds = unlocked,
                            newlyUnlockedSparkleTileIds = sparkles,
                        )
                    assertEquals(name, c.bool("expected_is_allowed"), sheet.isAllowed)
                    assertEquals(
                        name,
                        c.arr("expected_row_ids").map { requireNotNull(it.strictString()) },
                        sheet.rows.map { it.kind.wire },
                    )
                    assertEquals(
                        name,
                        c.arr("expected_row_titles").map { requireNotNull(it.strictString()) },
                        sheet.rows.map { it.title },
                    )
                    val expectedByRow =
                        c.arr("expected_tile_ids_by_row").map { rowArr ->
                            (rowArr as BroadcastJson.ArrVal).items.map {
                                requireNotNull(it.strictString())
                            }
                        }
                    assertEquals(name, expectedByRow, sheet.rows.map { r -> r.tiles.map { it.id } })
                    val actualSparkles =
                        sheet.rows.flatMap { it.tiles }.filter { it.hasSparkleDot }.map { it.id }
                    assertEquals(
                        name,
                        c.arr("expected_sparkle_tile_ids").map {
                            requireNotNull(it.strictString())
                        },
                        actualSparkles,
                    )
                    assertEquals(name, c.int("expected_total_tiles"), sheet.totalTileCount)
                }
                else -> error("Unknown kind in $name")
            }
        }
    }

    @Test
    fun sessionIsolationRapidFireWalkieAndAccountErasureVectorsPass() {
        val cases = root.arr("session_isolation_and_erasure_cases")
        assertTrue(cases.isNotEmpty())
        for (raw in cases) {
            val c = raw as BroadcastJson.ObjVal
            val name = c.str("name")
            val session = WalkieFlowSessionState()

            for (opRaw in c.arr("operations")) {
                val op = opRaw as BroadcastJson.ObjVal
                when (op.str("op")) {
                    "set_draft" ->
                        session.updateDraft(
                            threadId = op.str("thread_id"),
                            text = op.str("text"),
                            replyToMessageId = op.optStr("reply_to_id"),
                            spoilerArmed = op.bool("spoiler_armed"),
                            nowMs = op.long("now_ms"),
                        )
                    "set_pane" ->
                        session.setPaneForThread(
                            threadId = op.str("thread_id"),
                            pane = requireNotNull(ThreadFlowPane.fromWire(op.str("pane"))),
                        )
                    "start_capture" -> {
                        val cfg =
                            ChatRowSwipeConfig(
                                threadId = op.str("thread_id"),
                                threadKind =
                                    requireNotNull(ChatThreadKind.fromWire(op.str("thread_kind"))),
                                isTrusted = op.bool("is_trusted"),
                                isGuest = op.bool("is_guest"),
                            )
                        session.startCapture(
                            config = cfg,
                            mode = requireNotNull(ExpressCaptureMode.fromWire(op.str("mode"))),
                            nowMs = op.long("now_ms"),
                            preemptPolicy =
                                requireNotNull(
                                    PreemptCapturePolicy.fromWire(op.str("preempt_policy"))
                                ),
                        )
                    }
                    "update_transcript" ->
                        assertTrue(
                            name,
                            session.updateLiveTranscript(
                                expectedThreadId = op.str("expected_thread_id"),
                                rawTranscript = op.str("transcript"),
                            ),
                        )
                    "escalate_video" ->
                        assertTrue(
                            name,
                            session.escalateActiveToVideoCircle(
                                expectedThreadId = op.str("expected_thread_id"),
                                nowMs = op.long("now_ms"),
                            ),
                        )
                    "commit_capture" -> {
                        val res =
                            session.commitActiveCapture(
                                expectedThreadId = op.optStr("expected_thread_id"),
                                nowMs = op.long("now_ms"),
                            )
                        assertEquals(name, op.str("expected_status"), res.status.wire)
                        assertEquals(
                            name,
                            op.optStr("expected_recipient_id"),
                            res.committedCapture?.recipientThreadId,
                        )
                        assertEquals(
                            name,
                            op.optLong("expected_duration_ms"),
                            res.committedCapture?.durationMs,
                        )
                    }
                    "switch_thread" ->
                        session.switchThread(
                            newThreadId = op.optStr("new_thread_id"),
                            nowMs = op.long("now_ms"),
                            capturePolicy =
                                requireNotNull(
                                    ThreadSwitchCapturePolicy.fromWire(op.str("switch_policy"))
                                ),
                        )
                    "record_peer_ripple" ->
                        assertNotNull(
                            name,
                            session.recordPeerHorizonRipple(
                                peerId = op.str("peer_id"),
                                mode = requireNotNull(ExpressCaptureMode.fromWire(op.str("mode"))),
                                startedAtMs = op.long("started_at_ms"),
                                requestedTtlMs = op.optLong("ttl_ms"),
                            ),
                        )
                    "erase_thread" -> session.eraseThread(op.str("thread_id"))
                    "wipe_account" -> session.wipeForAccountDeletion()
                    else -> error("Unknown op in $name")
                }
            }

            assertEquals(name, c.optStr("expected_active_thread_id"), session.activeThreadId)
            assertEquals(name, c.bool("expected_has_active_capture"), session.activeCapture != null)
            assertEquals(
                name,
                c.optStr("expected_active_capture_thread_id"),
                session.activeCapture?.boundThreadId,
            )
            assertEquals(
                name,
                c.arr("expected_saved_draft_threads").mapTo(LinkedHashSet()) {
                    requireNotNull(it.strictString())
                },
                session.savedDraftThreadIds(),
            )
            for (dcRaw in c.arr("expected_draft_checks")) {
                val dc = dcRaw as BroadcastJson.ObjVal
                assertEquals(
                    name,
                    dc.str("expected_text"),
                    session.draftForThread(dc.str("thread_id")).text,
                )
            }
            for (pcRaw in c.arr("expected_pane_checks")) {
                val pc = pcRaw as BroadcastJson.ObjVal
                assertEquals(
                    name,
                    pc.str("expected_pane"),
                    session.paneForThread(pc.str("thread_id")).wire,
                )
            }
            val activeRipplePeers =
                session.activeHorizonRipples(c.long("ripple_check_now_ms")).map { it.peerId }
            assertEquals(
                name,
                c.arr("expected_active_ripple_peers").map { requireNotNull(it.strictString()) },
                activeRipplePeers,
            )
            val actualCommitted =
                session.committedCaptures().map {
                    Triple(it.recipientThreadId, it.mode.wire, it.durationMs)
                }
            val expectedCommitted =
                c.arr("expected_committed_recipients_and_modes").map { item ->
                    val o = item as BroadcastJson.ObjVal
                    Triple(o.str("recipient"), o.str("mode"), o.long("duration_ms"))
                }
            assertEquals(name, expectedCommitted, actualCommitted)
            assertEquals(name, c.bool("expected_is_completely_clean"), session.isCompletelyClean)
        }
    }

    @Test
    fun callMeLeadingSwipeGoldenVectorsAndAntiAccidentInvariants() {
        val c = root.obj("constants")
        assertEquals(WalkieFlowPolicy.CALL_ME_TRAY_WIDTH_DP, c.int("call_me_tray_width_dp"))
        assertEquals(
            WalkieFlowPolicy.CALL_ME_REVEAL_THRESHOLD_DP,
            c.int("call_me_reveal_threshold_dp"),
        )
        assertEquals(WalkieFlowPolicy.CALL_ME_WALKIE_DETENT_DP, c.int("call_me_walkie_detent_dp"))
        assertEquals(
            WalkieFlowPolicy.CALL_ME_WALKIE_CANCEL_HYSTERESIS_DP,
            c.int("call_me_walkie_cancel_hysteresis_dp"),
        )
        assertEquals(
            WalkieFlowPolicy.CALL_ME_VIDEO_CIRCLE_DETENT_DP,
            c.int("call_me_video_circle_detent_dp"),
        )
        assertEquals(
            WalkieFlowPolicy.CALL_ME_VIDEO_CIRCLE_CANCEL_HYSTERESIS_DP,
            c.int("call_me_video_circle_cancel_hysteresis_dp"),
        )
        assertEquals(
            WalkieFlowPolicy.CALL_ME_EXPRESS_MAX_RUBBERBAND_DP,
            c.int("call_me_express_max_rubberband_dp"),
        )

        val cases = root.arr("call_me_swipe_cases")
        assertTrue(cases.isNotEmpty())
        for (raw in cases) {
            val item = raw as BroadcastJson.ObjVal
            val name = item.str("name")
            val cfg =
                ChatRowSwipeConfig(
                    threadId = item.str("thread_id"),
                    threadKind = requireNotNull(ChatThreadKind.fromWire(item.str("thread_kind"))),
                    isRtl = item.bool("is_rtl"),
                    isTrusted = item.bool("is_trusted"),
                    isGuest = item.bool("is_guest"),
                    supportsCallMe = item.bool("supports_call_me"),
                )
            var state = ChatRowSwipeEngine.initialState()
            for (stepRaw in item.arr("steps")) {
                val step = stepRaw as BroadcastJson.ObjVal
                state =
                    ChatRowSwipeEngine.onDragStep(
                        state = state,
                        config = cfg,
                        rawDxDp = step.int("dx_dp"),
                        rawDyDp = step.int("dy_dp"),
                    )
            }
            assertEquals(name, item.str("expected_phase"), state.phase.wire)
            val outcome =
                ChatRowSwipeEngine.onGestureRelease(
                    state = state,
                    config = cfg,
                    elapsedCaptureMs = item.long("elapsed_capture_ms"),
                )
            assertEquals(name, item.str("expected_release_kind"), outcome.kind.wire)
            assertEquals(
                name,
                item.int("expected_settled_logical_dp"),
                outcome.settledLogicalOffsetDp,
            )
            assertEquals(
                name,
                item.int("expected_settled_visual_dp"),
                outcome.settledVisualOffsetXSignedDp,
            )
        }

        // Accessibility catalog places "Call me" FIRST on eligible 1:1 rows and omits it on
        // groups/untrusted/guests
        val directActions =
            ChatRowSwipeEngine.accessibilityActions(
                ChatRowSwipeConfig(threadId = "peer-maya", threadKind = ChatThreadKind.DIRECT)
            )
        assertEquals("call_me", directActions.first().id)
        assertEquals("Call me", directActions.first().label)

        val groupActions =
            ChatRowSwipeEngine.accessibilityActions(
                ChatRowSwipeConfig(
                    threadId = "group-kyoto",
                    threadKind = ChatThreadKind.GROUP,
                    supportsCallMe = true,
                )
            )
        assertTrue(groupActions.none { it.id == "call_me" })

        val untrustedActions =
            ChatRowSwipeEngine.accessibilityActions(
                ChatRowSwipeConfig(
                    threadId = "peer-stranger",
                    threadKind = ChatThreadKind.DIRECT,
                    isTrusted = false,
                    supportsCallMe = true,
                )
            )
        assertTrue(untrustedActions.none { it.id == "call_me" })

        val guestActions =
            ChatRowSwipeEngine.accessibilityActions(
                ChatRowSwipeConfig(
                    threadId = "peer-guest",
                    threadKind = ChatThreadKind.DIRECT,
                    isGuest = true,
                    supportsCallMe = true,
                )
            )
        assertTrue(guestActions.none { it.id == "call_me" })
    }

    @Test
    fun edgeBranchesVerticalDominanceCaptionTruncationAndSessionGuardsCovered() {
        // Vertical scroll rejection on chat row swipe and persistence on subsequent drag steps
        val cfg = ChatRowSwipeConfig(threadId = "peer-edge", allowSystemEdgeGuard = true)
        val verticalRejected =
            ChatRowSwipeEngine.onDragStep(
                ChatRowSwipeEngine.initialState(),
                cfg,
                rawDxDp = 4,
                rawDyDp = 30,
            )
        assertEquals(SwipeDirectionLock.VERTICAL_REJECTED, verticalRejected.directionLock)
        val stillRejected =
            ChatRowSwipeEngine.onDragStep(verticalRejected, cfg, rawDxDp = 120, rawDyDp = 30)
        assertEquals(SwipeDirectionLock.VERTICAL_REJECTED, stillRejected.directionLock)

        // LTR leading edge rejection & noop release
        val edgeRejected =
            ChatRowSwipeEngine.onDragStep(
                ChatRowSwipeEngine.initialState(),
                cfg,
                rawDxDp = 50,
                rawDyDp = 0,
                startXInRowDp = 8,
                rowWidthDp = 375,
            )
        assertEquals(SwipeDirectionLock.SYSTEM_EDGE_REJECTED, edgeRejected.directionLock)
        assertEquals(
            ChatRowReleaseKind.DISMISSED_NOOP,
            ChatRowSwipeEngine.onGestureRelease(edgeRejected, cfg, elapsedCaptureMs = 1000L).kind,
        )

        // Guest triage snap-open release width (-76dp)
        val guestCfg = ChatRowSwipeConfig(threadId = "guest-1", isGuest = true)
        val guestArmed =
            ChatRowSwipeEngine.onDragStep(
                ChatRowSwipeEngine.initialState(),
                guestCfg,
                rawDxDp = -45,
                rawDyDp = 0,
            )
        val guestReleased =
            ChatRowSwipeEngine.onGestureRelease(guestArmed, guestCfg, elapsedCaptureMs = 0L)
        assertEquals(-76, guestReleased.settledLogicalOffsetDp)

        // Caption sanitization over 280 chars
        val longCaption = "word ".repeat(80)
        assertEquals(
            WalkieFlowPolicy.MAX_CAPTION_CHARS,
            WalkieFlowPolicy.sanitizeCaptionPreview(longCaption).length,
        )

        // Bubble deliberate deep full-width escape (>= 120dp) vs vertical passthrough
        val bubbleEscape =
            ThreadRightwardFlowEngine.evaluateHorizontalGesture(
                ThreadGestureInput(
                    activePane = ThreadFlowPane.CHAT,
                    gestureOrigin = ThreadGestureOrigin.MESSAGE_BUBBLE,
                    rawDxDp = -125,
                    rawDyDp = 5,
                )
            )
        assertEquals(ThreadGestureOutcomeKind.STEP_PANE_FORWARD, bubbleEscape.outcome)
        assertEquals(ThreadFlowPane.PLANS_AND_PLAY, bubbleEscape.targetPane)

        val bubbleVert =
            ThreadRightwardFlowEngine.evaluateHorizontalGesture(
                ThreadGestureInput(
                    activePane = ThreadFlowPane.CHAT,
                    gestureOrigin = ThreadGestureOrigin.MESSAGE_BUBBLE,
                    rawDxDp = 12,
                    rawDyDp = 40,
                )
            )
        assertEquals(ThreadGestureOutcomeKind.VERTICAL_SCROLL_PASSTHROUGH, bubbleVert.outcome)

        val bubbleLeftVert =
            ThreadRightwardFlowEngine.evaluateHorizontalGesture(
                ThreadGestureInput(
                    activePane = ThreadFlowPane.CHAT,
                    gestureOrigin = ThreadGestureOrigin.MESSAGE_BUBBLE,
                    rawDxDp = -15,
                    rawDyDp = 45,
                )
            )
        assertEquals(ThreadGestureOutcomeKind.VERTICAL_SCROLL_PASSTHROUGH, bubbleLeftVert.outcome)

        val bubbleTinyLeft =
            ThreadRightwardFlowEngine.evaluateHorizontalGesture(
                ThreadGestureInput(
                    activePane = ThreadFlowPane.CHAT,
                    gestureOrigin = ThreadGestureOrigin.MESSAGE_BUBBLE,
                    rawDxDp = -4,
                    rawDyDp = 2,
                )
            )
        assertEquals(ThreadGestureOutcomeKind.BUBBLE_DETENT_GUARDED, bubbleTinyLeft.outcome)

        // Insufficient canvas forward & backward drags and vertical passthrough
        val shortFwd =
            ThreadRightwardFlowEngine.evaluateHorizontalGesture(
                ThreadGestureInput(activePane = ThreadFlowPane.CHAT, rawDxDp = -30, rawDyDp = 0)
            )
        assertEquals(ThreadGestureOutcomeKind.PANE_DRAG_INSUFFICIENT, shortFwd.outcome)
        val shortBack =
            ThreadRightwardFlowEngine.evaluateHorizontalGesture(
                ThreadGestureInput(
                    activePane = ThreadFlowPane.PLANS_AND_PLAY,
                    rawDxDp = 30,
                    rawDyDp = 0,
                )
            )
        assertEquals(ThreadGestureOutcomeKind.PANE_DRAG_INSUFFICIENT, shortBack.outcome)
        val canvasVert =
            ThreadRightwardFlowEngine.evaluateHorizontalGesture(
                ThreadGestureInput(activePane = ThreadFlowPane.CHAT, rawDxDp = 5, rawDyDp = 35)
            )
        assertEquals(ThreadGestureOutcomeKind.VERTICAL_SCROLL_PASSTHROUGH, canvasVert.outcome)
        assertEquals(0, ThreadRightwardFlowEngine.dampedBubbleOffsetDp(-10))

        // Session guard branches: untrusted start, empty draft clearing, pane reset to CHAT,
        // no-active-capture commit/cancel, mismatched transcript/escalate, ripple expiry pruning
        val session = WalkieFlowSessionState()
        assertEquals(
            CaptureCommitStatus.NO_ACTIVE_CAPTURE,
            session.cancelActiveCapture().status,
        )
        assertEquals(
            CaptureCommitStatus.NO_ACTIVE_CAPTURE,
            session.commitActiveCapture("peer-x", 1000L).status,
        )
        val rejectedStart =
            session.startCapture(
                ChatRowSwipeConfig(threadId = "untrusted", isTrusted = false),
                ExpressCaptureMode.WALKIE_PTT,
                1000L,
            )
        assertEquals(CaptureCommitStatus.REJECTED_UNTRUSTED, rejectedStart.rejectedReason)
        assertFalse(session.updateLiveTranscript("peer-x", "hello"))
        assertFalse(session.escalateActiveToVideoCircle("peer-x", 1000L))

        session.updateDraft("peer-x", "temp")
        assertEquals(setOf("peer-x"), session.savedDraftThreadIds())
        session.updateDraft("peer-x", "")
        assertTrue(session.savedDraftThreadIds().isEmpty())

        session.setPaneForThread("peer-x", ThreadFlowPane.MEDIA_RADIO_CAPSULES)
        assertEquals(ThreadFlowPane.MEDIA_RADIO_CAPSULES, session.paneForThread("peer-x"))
        session.setPaneForThread("peer-x", ThreadFlowPane.CHAT)
        assertEquals(ThreadFlowPane.CHAT, session.paneForThread("peer-x"))

        session.recordPeerHorizonRipple("peer-r", ExpressCaptureMode.WALKIE_PTT, 1000L, 2000L)
        assertEquals(1, session.activeHorizonRipples(2500L).size)
        assertTrue(session.activeHorizonRipples(3000L).isEmpty())
    }
}
