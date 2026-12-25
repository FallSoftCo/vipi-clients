package co.fallsoft.vipi.walkieflow

import kotlin.math.abs

/** Ordered horizontal panes inside any Floor `0` conversation thread (`0 -> +1 -> +2`). */
enum class ThreadFlowPane(val index: Int, val wire: String, val pillTitle: String) {
    CHAT(index = 0, wire = "chat", pillTitle = "Chat"),
    PLANS_AND_PLAY(index = 1, wire = "plans_and_play", pillTitle = "Plans"),
    MEDIA_RADIO_CAPSULES(index = 2, wire = "media_radio_capsules", pillTitle = "Media");

    fun nextPaneOrNull(): ThreadFlowPane? =
        when (this) {
            CHAT -> PLANS_AND_PLAY
            PLANS_AND_PLAY -> MEDIA_RADIO_CAPSULES
            MEDIA_RADIO_CAPSULES -> null
        }

    fun previousPaneOrNull(): ThreadFlowPane? =
        when (this) {
            CHAT -> null
            PLANS_AND_PLAY -> CHAT
            MEDIA_RADIO_CAPSULES -> PLANS_AND_PLAY
        }

    companion object {
        fun fromWire(raw: String?): ThreadFlowPane? = entries.firstOrNull { it.wire == raw }
    }
}

enum class ThreadGestureOrigin(val wire: String) {
    PANE_CANVAS("pane_canvas"),
    LEADING_EDGE("leading_edge"),
    MESSAGE_BUBBLE("message_bubble"),
    INTERACTIVE_CHILD("interactive_child");

    companion object {
        fun fromWire(raw: String?): ThreadGestureOrigin? = entries.firstOrNull { it.wire == raw }
    }
}

enum class ThreadGestureOutcomeKind(val wire: String) {
    SYSTEM_BACK_POP_TO_CHAT_LIST("system_back_pop_to_chat_list"),
    STEP_PANE_FORWARD("step_pane_forward"),
    STEP_PANE_BACKWARD("step_pane_backward"),
    PANE_DRAG_INSUFFICIENT("pane_drag_insufficient"),
    AT_LEADING_BOUNDARY("at_leading_boundary"),
    AT_TRAILING_BOUNDARY("at_trailing_boundary"),
    BUBBLE_REPLY_TRACKING("bubble_reply_tracking"),
    BUBBLE_REPLY_ARMED("bubble_reply_armed"),
    BUBBLE_DETENT_GUARDED("bubble_detent_guarded"),
    VERTICAL_SCROLL_PASSTHROUGH("vertical_scroll_passthrough"),
    CHILD_CONSUMED("child_consumed"),
}

data class ThreadGestureInput(
    val activePane: ThreadFlowPane,
    val isRtl: Boolean = false,
    val gestureOrigin: ThreadGestureOrigin = ThreadGestureOrigin.PANE_CANVAS,
    val touchStartXFraction: Double = 0.5,
    val rawDxDp: Int,
    val rawDyDp: Int = 0,
    val velocityXDpPerSec: Int = 0,
    val currentlyReplyArmed: Boolean = false,
    val reduceMotion: Boolean = false,
)

data class ThreadGestureResolution(
    val outcome: ThreadGestureOutcomeKind,
    val targetPane: ThreadFlowPane,
    val allowsSystemBackPop: Boolean,
    val triggersBubbleReply: Boolean = false,
    val bubbleReplyOffsetDp: Int = 0,
    val transitionDurationMs: Int,
    val emitsHapticTick: Boolean = false,
)

data class HeaderPeekPill(
    val pane: ThreadFlowPane,
    val index: Int,
    val id: String,
    val title: String,
    val isActive: Boolean,
)

data class ThreadFlowTransition(
    val fromPane: ThreadFlowPane,
    val targetPane: ThreadFlowPane,
    val transitionDurationMs: Int,
    val emitsHapticTick: Boolean,
)

enum class PlusSheetRowKind(val rowIndex: Int, val wire: String, val title: String) {
    EXPRESSIVE(rowIndex = 0, wire = "expressive", title = "Expressive"),
    PLAN(rowIndex = 1, wire = "plan", title = "Plan"),
    SURPRISE(rowIndex = 2, wire = "surprise", title = "Surprise"),
}

data class PlusSheetTileDescriptor(
    val id: String,
    val title: String,
    val row: PlusSheetRowKind,
    val slotIndex: Int,
    val targetPane: ThreadFlowPane,
    val hasSparkleDot: Boolean = false,
)

data class PlusSheetRowDescriptor(
    val kind: PlusSheetRowKind,
    val title: String,
    val tiles: List<PlusSheetTileDescriptor>,
)

data class PlusSheetLayout(
    val isAllowed: Boolean,
    val rows: List<PlusSheetRowDescriptor>,
    val totalTileCount: Int,
    val activeSparkleCount: Int,
)

/**
 * Pure In-Thread Rightward Flow navigation engine (`Chat -> Plans & Play -> Media, Radio &
 * Capsules`), OS leading-edge pop-back guard, bubble swipe-to-reply detent isolator, header peek
 * pills (`Chat · Plans · Media`), and compact 3-row `+` sheet catalog (*Expressive · Plan ·
 * Surprise*).
 */
object ThreadRightwardFlowEngine {
    private val CANONICAL_PLUS_TILES: List<PlusSheetTileDescriptor> =
        listOf(
            PlusSheetTileDescriptor(
                id = "photo_video",
                title = "Photo & Video",
                row = PlusSheetRowKind.EXPRESSIVE,
                slotIndex = 0,
                targetPane = ThreadFlowPane.CHAT,
            ),
            PlusSheetTileDescriptor(
                id = "cutout_stickers",
                title = "Cutout Stickers",
                row = PlusSheetRowKind.EXPRESSIVE,
                slotIndex = 1,
                targetPane = ThreadFlowPane.CHAT,
            ),
            PlusSheetTileDescriptor(
                id = "layered_collage",
                title = "Collage",
                row = PlusSheetRowKind.EXPRESSIVE,
                slotIndex = 2,
                targetPane = ThreadFlowPane.PLANS_AND_PLAY,
            ),
            PlusSheetTileDescriptor(
                id = "spoiler_veil",
                title = "Spoiler",
                row = PlusSheetRowKind.EXPRESSIVE,
                slotIndex = 3,
                targetPane = ThreadFlowPane.CHAT,
            ),
            PlusSheetTileDescriptor(
                id = "trip_planner",
                title = "Trip",
                row = PlusSheetRowKind.PLAN,
                slotIndex = 0,
                targetPane = ThreadFlowPane.PLANS_AND_PLAY,
            ),
            PlusSheetTileDescriptor(
                id = "event_invite",
                title = "Event",
                row = PlusSheetRowKind.PLAN,
                slotIndex = 1,
                targetPane = ThreadFlowPane.PLANS_AND_PLAY,
            ),
            PlusSheetTileDescriptor(
                id = "tab_split",
                title = "Tab Split",
                row = PlusSheetRowKind.PLAN,
                slotIndex = 2,
                targetPane = ThreadFlowPane.PLANS_AND_PLAY,
            ),
            PlusSheetTileDescriptor(
                id = "checklist_availability",
                title = "Checklist & Time",
                row = PlusSheetRowKind.PLAN,
                slotIndex = 3,
                targetPane = ThreadFlowPane.PLANS_AND_PLAY,
            ),
            PlusSheetTileDescriptor(
                id = "time_capsule",
                title = "Time Capsule",
                row = PlusSheetRowKind.SURPRISE,
                slotIndex = 0,
                targetPane = ThreadFlowPane.MEDIA_RADIO_CAPSULES,
            ),
            PlusSheetTileDescriptor(
                id = "field_note",
                title = "Field Note",
                row = PlusSheetRowKind.SURPRISE,
                slotIndex = 1,
                targetPane = ThreadFlowPane.MEDIA_RADIO_CAPSULES,
            ),
            PlusSheetTileDescriptor(
                id = "lucky_envelope",
                title = "Lucky Envelope",
                row = PlusSheetRowKind.SURPRISE,
                slotIndex = 2,
                targetPane = ThreadFlowPane.PLANS_AND_PLAY,
            ),
            PlusSheetTileDescriptor(
                id = "party_games",
                title = "Party Games",
                row = PlusSheetRowKind.SURPRISE,
                slotIndex = 3,
                targetPane = ThreadFlowPane.PLANS_AND_PLAY,
            ),
        )

    fun isTouchInLeadingEdge(isRtl: Boolean, touchStartXFraction: Double): Boolean {
        if (!touchStartXFraction.isFinite() || touchStartXFraction !in 0.0..1.0) return false
        return if (isRtl) {
            touchStartXFraction >= WalkieFlowPolicy.SYSTEM_BACK_EDGE_RTL_MIN_FRACTION
        } else {
            touchStartXFraction <= WalkieFlowPolicy.SYSTEM_BACK_EDGE_MAX_FRACTION
        }
    }

    /**
     * OS Leading-Edge Pop-Back Guard: returns `true` ONLY when `activePane == CHAT` and the touch
     * starts inside the OS leading-edge band. From `PLANS_AND_PLAY` or `MEDIA_RADIO_CAPSULES`,
     * returns `false` so leading-edge swipes step left one pane (`+2 -> +1`, `+1 -> 0`) instead of
     * popping out to the Chat List.
     */
    fun shouldAllowSystemBackPop(
        activePane: ThreadFlowPane,
        isRtl: Boolean,
        touchStartXFraction: Double,
    ): Boolean =
        activePane == ThreadFlowPane.CHAT && isTouchInLeadingEdge(isRtl, touchStartXFraction)

    fun headerPeekPills(activePane: ThreadFlowPane): List<HeaderPeekPill> =
        ThreadFlowPane.entries.map { pane ->
            HeaderPeekPill(
                pane = pane,
                index = pane.index,
                id = pane.wire,
                title = pane.pillTitle,
                isActive = pane == activePane,
            )
        }

    fun jumpToPill(
        currentPane: ThreadFlowPane,
        targetPane: ThreadFlowPane,
        reduceMotion: Boolean = false,
    ): ThreadFlowTransition {
        val duration =
            if (reduceMotion) WalkieFlowPolicy.MOTION_REDUCED_FADE_MS
            else WalkieFlowPolicy.MOTION_SPRING_MS
        return ThreadFlowTransition(
            fromPane = currentPane,
            targetPane = targetPane,
            transitionDurationMs = duration,
            emitsHapticTick = !reduceMotion && currentPane != targetPane,
        )
    }

    fun buildPlusSheetCatalog(
        isTrustedThread: Boolean = true,
        unlockedTileIds: Set<String>? = null,
        newlyUnlockedSparkleTileIds: Set<String> = emptySet(),
    ): PlusSheetLayout {
        if (!isTrustedThread) {
            return PlusSheetLayout(
                isAllowed = false,
                rows = emptyList(),
                totalTileCount = 0,
                activeSparkleCount = 0,
            )
        }
        var sparklesAllocated = 0
        val filtered = ArrayList<PlusSheetTileDescriptor>(CANONICAL_PLUS_TILES.size)
        for (tile in CANONICAL_PLUS_TILES) {
            if (unlockedTileIds != null && tile.id !in unlockedTileIds) continue
            val getsSparkle =
                tile.id in newlyUnlockedSparkleTileIds &&
                    sparklesAllocated < WalkieFlowPolicy.PLUS_SHEET_MAX_SPARKLE_DOTS
            if (getsSparkle) sparklesAllocated++
            filtered += tile.copy(hasSparkleDot = getsSparkle)
        }
        val rows =
            PlusSheetRowKind.entries.mapNotNull { rowKind ->
                val rowTiles =
                    filtered
                        .filter { it.row == rowKind }
                        .take(WalkieFlowPolicy.PLUS_SHEET_MAX_TILES_PER_ROW)
                if (rowTiles.isEmpty()) null
                else PlusSheetRowDescriptor(kind = rowKind, title = rowKind.title, tiles = rowTiles)
            }
        return PlusSheetLayout(
            isAllowed = true,
            rows = rows,
            totalTileCount = rows.sumOf { it.tiles.size },
            activeSparkleCount = sparklesAllocated,
        )
    }

    fun evaluateHorizontalGesture(input: ThreadGestureInput): ThreadGestureResolution {
        val duration =
            if (input.reduceMotion) WalkieFlowPolicy.MOTION_REDUCED_FADE_MS
            else WalkieFlowPolicy.MOTION_SPRING_MS

        if (input.gestureOrigin == ThreadGestureOrigin.INTERACTIVE_CHILD) {
            return ThreadGestureResolution(
                outcome = ThreadGestureOutcomeKind.CHILD_CONSUMED,
                targetPane = input.activePane,
                allowsSystemBackPop = false,
                transitionDurationMs = duration,
            )
        }

        val sign = ChatRowSwipeEngine.directionSign(input.isRtl)
        val logicalDx = input.rawDxDp * sign
        val logicalVx = input.velocityXDpPerSec * sign
        val inLeadingEdge =
            input.gestureOrigin == ThreadGestureOrigin.LEADING_EDGE ||
                isTouchInLeadingEdge(input.isRtl, input.touchStartXFraction)

        if (input.activePane == ThreadFlowPane.CHAT && inLeadingEdge && logicalDx >= 0) {
            return ThreadGestureResolution(
                outcome = ThreadGestureOutcomeKind.SYSTEM_BACK_POP_TO_CHAT_LIST,
                targetPane = ThreadFlowPane.CHAT,
                allowsSystemBackPop = true,
                transitionDurationMs = duration,
            )
        }

        if (
            input.activePane == ThreadFlowPane.CHAT &&
                input.gestureOrigin == ThreadGestureOrigin.MESSAGE_BUBBLE
        ) {
            return evaluateBubbleGesture(input, logicalDx, duration)
        }

        val absDx = abs(input.rawDxDp)
        val absDy = abs(input.rawDyDp)
        val horizontalDominates =
            absDx >= WalkieFlowPolicy.TOUCH_SLOP_DP &&
                absDx.toLong() * 10_000L >=
                    absDy.toLong() * WalkieFlowPolicy.HORIZONTAL_DOMINANCE_RATIO_BP
        if (!horizontalDominates) {
            return ThreadGestureResolution(
                outcome = ThreadGestureOutcomeKind.VERTICAL_SCROLL_PASSTHROUGH,
                targetPane = input.activePane,
                allowsSystemBackPop = false,
                transitionDurationMs = duration,
            )
        }

        return if (logicalDx < 0) {
            evaluateForwardStep(input, -logicalDx, -logicalVx, duration)
        } else {
            evaluateBackwardStep(input, logicalDx, logicalVx, duration)
        }
    }

    private fun evaluateBubbleGesture(
        input: ThreadGestureInput,
        logicalDx: Int,
        duration: Int,
    ): ThreadGestureResolution {
        val absDx = abs(logicalDx)
        val absDy = abs(input.rawDyDp)
        if (logicalDx > 0) {
            val bubbleDominates =
                absDx.toLong() * 10_000L >
                    absDy.toLong() * WalkieFlowPolicy.BUBBLE_HORIZONTAL_DOMINANCE_RATIO_BP
            if (!bubbleDominates && !input.currentlyReplyArmed) {
                return ThreadGestureResolution(
                    outcome = ThreadGestureOutcomeKind.VERTICAL_SCROLL_PASSTHROUGH,
                    targetPane = ThreadFlowPane.CHAT,
                    allowsSystemBackPop = false,
                    transitionDurationMs = duration,
                )
            }
            val damped = dampedBubbleOffsetDp(logicalDx)
            val armed =
                logicalDx >= WalkieFlowPolicy.BUBBLE_REPLY_ARM_DP ||
                    (input.currentlyReplyArmed &&
                        logicalDx >= WalkieFlowPolicy.BUBBLE_REPLY_DISARM_DP)
            val didJustArm = armed && !input.currentlyReplyArmed && !input.reduceMotion
            return ThreadGestureResolution(
                outcome =
                    if (armed) ThreadGestureOutcomeKind.BUBBLE_REPLY_ARMED
                    else ThreadGestureOutcomeKind.BUBBLE_REPLY_TRACKING,
                targetPane = ThreadFlowPane.CHAT,
                allowsSystemBackPop = false,
                triggersBubbleReply = armed,
                bubbleReplyOffsetDp = damped,
                transitionDurationMs = duration,
                emitsHapticTick = didJustArm,
            )
        }

        val forwardPullDp = -logicalDx
        val horizontalDominates =
            forwardPullDp >= WalkieFlowPolicy.TOUCH_SLOP_DP &&
                forwardPullDp.toLong() * 10_000L >=
                    absDy.toLong() * WalkieFlowPolicy.HORIZONTAL_DOMINANCE_RATIO_BP
        if (!horizontalDominates && forwardPullDp < WalkieFlowPolicy.TOUCH_SLOP_DP) {
            return ThreadGestureResolution(
                outcome = ThreadGestureOutcomeKind.BUBBLE_DETENT_GUARDED,
                targetPane = ThreadFlowPane.CHAT,
                allowsSystemBackPop = false,
                transitionDurationMs = duration,
            )
        }
        if (!horizontalDominates) {
            return ThreadGestureResolution(
                outcome = ThreadGestureOutcomeKind.VERTICAL_SCROLL_PASSTHROUGH,
                targetPane = ThreadFlowPane.CHAT,
                allowsSystemBackPop = false,
                transitionDurationMs = duration,
            )
        }
        if (forwardPullDp < WalkieFlowPolicy.BUBBLE_PANE_ESCAPE_COMMIT_DP) {
            return ThreadGestureResolution(
                outcome = ThreadGestureOutcomeKind.BUBBLE_DETENT_GUARDED,
                targetPane = ThreadFlowPane.CHAT,
                allowsSystemBackPop = false,
                transitionDurationMs = duration,
            )
        }
        return ThreadGestureResolution(
            outcome = ThreadGestureOutcomeKind.STEP_PANE_FORWARD,
            targetPane = ThreadFlowPane.PLANS_AND_PLAY,
            allowsSystemBackPop = false,
            transitionDurationMs = duration,
            emitsHapticTick = !input.reduceMotion,
        )
    }

    fun dampedBubbleOffsetDp(positiveLogicalDxDp: Int): Int {
        if (positiveLogicalDxDp <= 0) return 0
        val start = WalkieFlowPolicy.BUBBLE_REPLY_RESISTANCE_START_DP
        val raw =
            if (positiveLogicalDxDp <= start) {
                positiveLogicalDxDp
            } else {
                start +
                    ((positiveLogicalDxDp - start) *
                        WalkieFlowPolicy.BUBBLE_REPLY_RESISTANCE_PERCENT) / 100
            }
        return raw.coerceAtMost(WalkieFlowPolicy.BUBBLE_REPLY_MAX_DP)
    }

    private fun evaluateForwardStep(
        input: ThreadGestureInput,
        forwardPullDp: Int,
        forwardVelDpPerSec: Int,
        duration: Int,
    ): ThreadGestureResolution {
        val commits =
            forwardPullDp >= WalkieFlowPolicy.PANE_SWIPE_COMMIT_DP ||
                (forwardPullDp >= WalkieFlowPolicy.PANE_FLING_MIN_DRAG_DP &&
                    forwardVelDpPerSec >= WalkieFlowPolicy.PANE_FLING_VELOCITY_DP_PER_SEC)
        if (!commits) {
            return ThreadGestureResolution(
                outcome = ThreadGestureOutcomeKind.PANE_DRAG_INSUFFICIENT,
                targetPane = input.activePane,
                allowsSystemBackPop = false,
                transitionDurationMs = duration,
            )
        }
        val next = input.activePane.nextPaneOrNull()
        return if (next != null) {
            ThreadGestureResolution(
                outcome = ThreadGestureOutcomeKind.STEP_PANE_FORWARD,
                targetPane = next,
                allowsSystemBackPop = false,
                transitionDurationMs = duration,
                emitsHapticTick = !input.reduceMotion,
            )
        } else {
            ThreadGestureResolution(
                outcome = ThreadGestureOutcomeKind.AT_TRAILING_BOUNDARY,
                targetPane = input.activePane,
                allowsSystemBackPop = false,
                transitionDurationMs = duration,
            )
        }
    }

    private fun evaluateBackwardStep(
        input: ThreadGestureInput,
        backwardPullDp: Int,
        backwardVelDpPerSec: Int,
        duration: Int,
    ): ThreadGestureResolution {
        val commits =
            backwardPullDp >= WalkieFlowPolicy.PANE_SWIPE_COMMIT_DP ||
                (backwardPullDp >= WalkieFlowPolicy.PANE_FLING_MIN_DRAG_DP &&
                    backwardVelDpPerSec >= WalkieFlowPolicy.PANE_FLING_VELOCITY_DP_PER_SEC)
        if (!commits) {
            return ThreadGestureResolution(
                outcome = ThreadGestureOutcomeKind.PANE_DRAG_INSUFFICIENT,
                targetPane = input.activePane,
                allowsSystemBackPop = false,
                transitionDurationMs = duration,
            )
        }
        val prev = input.activePane.previousPaneOrNull()
        return if (prev != null) {
            ThreadGestureResolution(
                outcome = ThreadGestureOutcomeKind.STEP_PANE_BACKWARD,
                targetPane = prev,
                allowsSystemBackPop = false,
                transitionDurationMs = duration,
                emitsHapticTick = !input.reduceMotion,
            )
        } else {
            ThreadGestureResolution(
                outcome = ThreadGestureOutcomeKind.AT_LEADING_BOUNDARY,
                targetPane = ThreadFlowPane.CHAT,
                allowsSystemBackPop = false,
                transitionDurationMs = duration,
            )
        }
    }
}
