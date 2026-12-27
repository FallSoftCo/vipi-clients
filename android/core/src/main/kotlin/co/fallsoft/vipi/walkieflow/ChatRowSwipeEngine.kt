package co.fallsoft.vipi.walkieflow

import kotlin.math.abs

/** Immutable per-row configuration driving Floor `0` split horizontal swipe physics. */
data class ChatRowSwipeConfig(
    val threadId: String,
    val threadKind: ChatThreadKind = ChatThreadKind.DIRECT,
    val isRtl: Boolean = false,
    val isTrusted: Boolean = true,
    val isGuest: Boolean = false,
    val isPinned: Boolean = false,
    val isMuted: Boolean = false,
    val isArchived: Boolean = false,
    val isUnread: Boolean = false,
    val isIosPlatform: Boolean = false,
    val hasPtChannelEntitlement: Boolean = false,
    val captionsEnabled: Boolean = true,
    val captionLanguageTag: String? = null,
    val allowSystemEdgeGuard: Boolean = false,
    val reduceMotion: Boolean = false,
    val supportsCallMe: Boolean = (threadKind == ChatThreadKind.DIRECT && isTrusted && !isGuest),
) {
    /**
     * Strictly enforces that `"Call me"` leading swipe only exists on trusted non-guest 1:1 rows.
     */
    val effectiveSupportsCallMe: Boolean
        get() = supportsCallMe && threadKind == ChatThreadKind.DIRECT && isTrusted && !isGuest

    val walkieDetentDp: Int
        get() =
            if (effectiveSupportsCallMe) WalkieFlowPolicy.CALL_ME_WALKIE_DETENT_DP
            else WalkieFlowPolicy.WALKIE_DETENT_DP

    val walkieCancelHysteresisDp: Int
        get() =
            if (effectiveSupportsCallMe) WalkieFlowPolicy.CALL_ME_WALKIE_CANCEL_HYSTERESIS_DP
            else WalkieFlowPolicy.WALKIE_CANCEL_HYSTERESIS_DP

    val videoCircleDetentDp: Int
        get() =
            if (effectiveSupportsCallMe) WalkieFlowPolicy.CALL_ME_VIDEO_CIRCLE_DETENT_DP
            else WalkieFlowPolicy.VIDEO_CIRCLE_DETENT_DP

    val videoCircleCancelHysteresisDp: Int
        get() =
            if (effectiveSupportsCallMe) WalkieFlowPolicy.CALL_ME_VIDEO_CIRCLE_CANCEL_HYSTERESIS_DP
            else WalkieFlowPolicy.VIDEO_CIRCLE_CANCEL_HYSTERESIS_DP

    val expressMaxRubberbandDp: Int
        get() =
            if (effectiveSupportsCallMe) WalkieFlowPolicy.CALL_ME_EXPRESS_MAX_RUBBERBAND_DP
            else WalkieFlowPolicy.EXPRESS_MAX_RUBBERBAND_DP

    fun resolvedWalkieRail(): WalkieTransportRail =
        if (isIosPlatform && hasPtChannelEntitlement) {
            WalkieTransportRail.PT_CHANNEL_MANAGER
        } else {
            WalkieTransportRail.VOICE_CLIP_APP_GROUP_MVP
        }
}

/** Deterministic snapshot of a single Floor `0` chat-row swipe gesture. */
data class ChatRowGestureState(
    val directionLock: SwipeDirectionLock = SwipeDirectionLock.UNLOCKED,
    val phase: ChatRowSwipePhase = ChatRowSwipePhase.IDLE,
    val activeExpressMode: ExpressCaptureMode? = null,
    val peakExpressMode: ExpressCaptureMode? = null,
    val logicalOffsetDp: Int = 0,
    val visualTranslationXSignedDp: Int = 0,
    val isInCancelZone: Boolean = false,
    val emitsDetentHaptic: Boolean = false,
    val availableTriageActions: List<TriageActionKind> = emptyList(),
    val transportRail: WalkieTransportRail? = null,
    val maxCaptureDurationMs: Long? = null,
    val videoAspectRatio: String? = null,
)

enum class ChatRowReleaseKind(val wire: String) {
    DISMISSED_NOOP("dismissed_noop"),
    SETTLED_CALL_ME_OPEN("settled_call_me_open"),
    CANCELLED_IN_CANCEL_ZONE("cancelled_in_cancel_zone"),
    DISCARDED_TOO_SHORT("discarded_too_short"),
    COMMITTED_WALKIE_PTT("committed_walkie_ptt"),
    COMMITTED_VIDEO_CIRCLE("committed_video_circle"),
    SETTLED_TRIAGE_OPEN("settled_triage_open"),
}

data class ChatRowReleaseOutcome(
    val kind: ChatRowReleaseKind,
    val settledLogicalOffsetDp: Int,
    val settledVisualOffsetXSignedDp: Int,
    val committedCapture: CommittedExpressCapture? = null,
    val revealedTriageActions: List<TriageActionKind> = emptyList(),
)

/**
 * Pure split horizontal chat-row swipe engine:
 * - Trailing swipe (`left` in LTR, `right` in RTL) -> Triage (`pin`, `unread`, `mute`, `archive`).
 * - Leading swipe (`right` in LTR, `left` in RTL) -> Express (`Walkie PTT` -> `Video Circle`).
 * - Direction lock at `>= touchSlopDp` prevents mid-gesture Express <-> Triage flips.
 */
object ChatRowSwipeEngine {
    fun initialState(): ChatRowGestureState = ChatRowGestureState()

    /** Positive = leading (Express), negative = trailing (Triage), mirrored cleanly in RTL. */
    fun logicalLeadingDeltaDp(rawDxDp: Int, isRtl: Boolean): Int = if (isRtl) -rawDxDp else rawDxDp

    fun directionSign(isRtl: Boolean): Int = if (isRtl) -1 else 1

    fun triageActionsForRow(isGuest: Boolean): List<TriageActionKind> =
        if (isGuest) {
            listOf(TriageActionKind.UNREAD, TriageActionKind.MUTE)
        } else {
            listOf(
                TriageActionKind.PIN,
                TriageActionKind.UNREAD,
                TriageActionKind.MUTE,
                TriageActionKind.ARCHIVE,
            )
        }

    /** Stable VoiceOver / TalkBack custom action catalog for a Chat List row. */
    fun accessibilityActions(config: ChatRowSwipeConfig): List<ChatRowAccessibilityAction> {
        val actions = ArrayList<ChatRowAccessibilityAction>(7)
        if (config.effectiveSupportsCallMe) {
            actions +=
                ChatRowAccessibilityAction(
                    id = "call_me",
                    label = "Call me",
                    category = "call_me",
                )
        }
        if (config.isTrusted && !config.isGuest) {
            actions +=
                ChatRowAccessibilityAction(
                    id = "walkie_talkie",
                    label = "Walkie-talkie",
                    category = "express",
                )
            actions +=
                ChatRowAccessibilityAction(
                    id = "video_circle",
                    label = "Video circle",
                    category = "express",
                )
        }
        if (!config.isGuest) {
            actions +=
                ChatRowAccessibilityAction(
                    id = "pin",
                    label = if (config.isPinned) "Unpin" else "Pin",
                    category = "triage",
                )
        }
        actions +=
            ChatRowAccessibilityAction(
                id = "mute",
                label = if (config.isMuted) "Unmute" else "Mute",
                category = "triage",
            )
        if (!config.isGuest) {
            actions +=
                ChatRowAccessibilityAction(
                    id = "archive",
                    label = if (config.isArchived) "Unarchive" else "Archive",
                    category = "triage",
                )
        }
        actions +=
            ChatRowAccessibilityAction(
                id = "mark_unread",
                label = if (config.isUnread) "Mark read" else "Mark unread",
                category = "triage",
            )
        return actions
    }

    fun onDragStep(
        state: ChatRowGestureState,
        config: ChatRowSwipeConfig,
        rawDxDp: Int,
        rawDyDp: Int,
        startXInRowDp: Int = 100,
        rowWidthDp: Int = 375,
    ): ChatRowGestureState {
        if (
            state.directionLock == SwipeDirectionLock.SYSTEM_EDGE_REJECTED ||
                state.directionLock == SwipeDirectionLock.VERTICAL_REJECTED
        ) {
            return state.copy(emitsDetentHaptic = false)
        }

        val resolvedLock =
            if (state.directionLock != SwipeDirectionLock.UNLOCKED) {
                state.directionLock
            } else {
                resolveInitialLock(config, rawDxDp, rawDyDp, startXInRowDp, rowWidthDp)
            }

        return when (resolvedLock) {
            SwipeDirectionLock.UNLOCKED ->
                state.copy(
                    directionLock = SwipeDirectionLock.UNLOCKED,
                    phase = ChatRowSwipePhase.IDLE,
                    logicalOffsetDp = 0,
                    visualTranslationXSignedDp = 0,
                    emitsDetentHaptic = false,
                )
            SwipeDirectionLock.SYSTEM_EDGE_REJECTED,
            SwipeDirectionLock.VERTICAL_REJECTED ->
                ChatRowGestureState(
                    directionLock = resolvedLock,
                    phase = ChatRowSwipePhase.REJECTED_AXIS_OR_EDGE,
                )
            SwipeDirectionLock.EXPRESS -> stepLockedExpress(state, config, rawDxDp)
            SwipeDirectionLock.TRIAGE -> stepLockedTriage(state, config, rawDxDp)
        }
    }

    private fun resolveInitialLock(
        config: ChatRowSwipeConfig,
        rawDxDp: Int,
        rawDyDp: Int,
        startXInRowDp: Int,
        rowWidthDp: Int,
    ): SwipeDirectionLock {
        if (config.allowSystemEdgeGuard && rowWidthDp > 0) {
            val inBackEdge =
                if (config.isRtl) {
                    (rowWidthDp - startXInRowDp) < WalkieFlowPolicy.LEADING_EDGE_POP_DP
                } else {
                    startXInRowDp < WalkieFlowPolicy.LEADING_EDGE_POP_DP
                }
            if (inBackEdge) return SwipeDirectionLock.SYSTEM_EDGE_REJECTED
        }
        val absDx = abs(rawDxDp)
        val absDy = abs(rawDyDp)
        if (absDx < WalkieFlowPolicy.TOUCH_SLOP_DP && absDy < WalkieFlowPolicy.TOUCH_SLOP_DP) {
            return SwipeDirectionLock.UNLOCKED
        }
        val horizontalDominates =
            absDx.toLong() * 10_000L >=
                absDy.toLong() * WalkieFlowPolicy.HORIZONTAL_DOMINANCE_RATIO_BP
        if (!horizontalDominates && absDy >= WalkieFlowPolicy.TOUCH_SLOP_DP) {
            return SwipeDirectionLock.VERTICAL_REJECTED
        }
        if (absDx < WalkieFlowPolicy.TOUCH_SLOP_DP) return SwipeDirectionLock.UNLOCKED
        val logicalDx = logicalLeadingDeltaDp(rawDxDp, config.isRtl)
        return if (logicalDx > 0) SwipeDirectionLock.EXPRESS else SwipeDirectionLock.TRIAGE
    }

    private fun stepLockedExpress(
        state: ChatRowGestureState,
        config: ChatRowSwipeConfig,
        rawDxDp: Int,
    ): ChatRowGestureState {
        if (!config.isTrusted || config.isGuest) {
            return ChatRowGestureState(
                directionLock = SwipeDirectionLock.EXPRESS,
                phase = ChatRowSwipePhase.REJECTED_UNTRUSTED,
            )
        }
        val sign = directionSign(config.isRtl)
        val pullDp =
            logicalLeadingDeltaDp(rawDxDp, config.isRtl).coerceIn(0, config.expressMaxRubberbandDp)
        val prevPeak = state.peakExpressMode

        val nextPeak: ExpressCaptureMode?
        val nextActive: ExpressCaptureMode?
        val nextPhase: ChatRowSwipePhase
        val cancelZone: Boolean

        when {
            pullDp >= config.videoCircleDetentDp -> {
                nextPeak = ExpressCaptureMode.VIDEO_CIRCLE
                nextActive = ExpressCaptureMode.VIDEO_CIRCLE
                nextPhase = ChatRowSwipePhase.EXPRESS_VIDEO_CIRCLE
                cancelZone = false
            }
            prevPeak == ExpressCaptureMode.VIDEO_CIRCLE -> {
                nextPeak = ExpressCaptureMode.VIDEO_CIRCLE
                if (pullDp >= config.videoCircleCancelHysteresisDp) {
                    nextActive = ExpressCaptureMode.VIDEO_CIRCLE
                    nextPhase = ChatRowSwipePhase.EXPRESS_VIDEO_CIRCLE
                    cancelZone = false
                } else {
                    nextActive = null
                    nextPhase = ChatRowSwipePhase.EXPRESS_CANCEL_ZONE
                    cancelZone = true
                }
            }
            pullDp >= config.walkieDetentDp -> {
                nextPeak = ExpressCaptureMode.WALKIE_PTT
                nextActive = ExpressCaptureMode.WALKIE_PTT
                nextPhase = ChatRowSwipePhase.EXPRESS_WALKIE_PTT
                cancelZone = false
            }
            prevPeak == ExpressCaptureMode.WALKIE_PTT -> {
                nextPeak = ExpressCaptureMode.WALKIE_PTT
                if (pullDp >= config.walkieCancelHysteresisDp) {
                    nextActive = ExpressCaptureMode.WALKIE_PTT
                    nextPhase = ChatRowSwipePhase.EXPRESS_WALKIE_PTT
                    cancelZone = false
                } else {
                    nextActive = null
                    nextPhase = ChatRowSwipePhase.EXPRESS_CANCEL_ZONE
                    cancelZone = true
                }
            }
            config.effectiveSupportsCallMe &&
                pullDp >= WalkieFlowPolicy.CALL_ME_REVEAL_THRESHOLD_DP -> {
                nextPeak = null
                nextActive = null
                nextPhase = ChatRowSwipePhase.CALL_ME_ARMED
                cancelZone = false
            }
            config.effectiveSupportsCallMe -> {
                nextPeak = null
                nextActive = null
                nextPhase = ChatRowSwipePhase.CALL_ME_PEEK
                cancelZone = false
            }
            else -> {
                nextPeak = null
                nextActive = null
                nextPhase = ChatRowSwipePhase.EXPRESS_PEEK
                cancelZone = false
            }
        }

        val crossedDetent =
            !config.reduceMotion &&
                nextPhase != state.phase &&
                (nextPhase == ChatRowSwipePhase.CALL_ME_ARMED ||
                    nextPhase == ChatRowSwipePhase.EXPRESS_WALKIE_PTT ||
                    nextPhase == ChatRowSwipePhase.EXPRESS_VIDEO_CIRCLE ||
                    nextPhase == ChatRowSwipePhase.EXPRESS_CANCEL_ZONE)

        val rail =
            if (nextActive == ExpressCaptureMode.WALKIE_PTT) config.resolvedWalkieRail() else null
        val maxDuration = nextActive?.maxDurationMs
        val aspect =
            if (nextActive == ExpressCaptureMode.VIDEO_CIRCLE) {
                WalkieFlowPolicy.VIDEO_CIRCLE_ASPECT_RATIO
            } else {
                null
            }

        return ChatRowGestureState(
            directionLock = SwipeDirectionLock.EXPRESS,
            phase = nextPhase,
            activeExpressMode = nextActive,
            peakExpressMode = nextPeak,
            logicalOffsetDp = pullDp,
            visualTranslationXSignedDp = pullDp * sign,
            isInCancelZone = cancelZone,
            emitsDetentHaptic = crossedDetent,
            availableTriageActions = emptyList(),
            transportRail = rail,
            maxCaptureDurationMs = maxDuration,
            videoAspectRatio = aspect,
        )
    }

    private fun stepLockedTriage(
        state: ChatRowGestureState,
        config: ChatRowSwipeConfig,
        rawDxDp: Int,
    ): ChatRowGestureState {
        val sign = directionSign(config.isRtl)
        val trayWidth =
            if (config.isGuest) WalkieFlowPolicy.TRIAGE_GUEST_TRAY_WIDTH_DP
            else WalkieFlowPolicy.TRIAGE_TRAY_WIDTH_DP
        val threshold =
            if (config.isGuest) WalkieFlowPolicy.TRIAGE_GUEST_REVEAL_THRESHOLD_DP
            else WalkieFlowPolicy.TRIAGE_REVEAL_THRESHOLD_DP
        val maxPull = trayWidth + WalkieFlowPolicy.TRIAGE_OVERSHOOT_ALLOWANCE_DP
        val triagePullDp = (-logicalLeadingDeltaDp(rawDxDp, config.isRtl)).coerceIn(0, maxPull)
        val nextPhase =
            if (triagePullDp >= threshold) ChatRowSwipePhase.TRIAGE_ARMED
            else ChatRowSwipePhase.TRIAGE_PEEK
        val logicalOffset = -triagePullDp
        val haptic =
            !config.reduceMotion &&
                nextPhase != state.phase &&
                nextPhase == ChatRowSwipePhase.TRIAGE_ARMED
        return ChatRowGestureState(
            directionLock = SwipeDirectionLock.TRIAGE,
            phase = nextPhase,
            logicalOffsetDp = logicalOffset,
            visualTranslationXSignedDp = logicalOffset * sign,
            emitsDetentHaptic = haptic,
            availableTriageActions = triageActionsForRow(config.isGuest),
        )
    }

    fun onGestureRelease(
        state: ChatRowGestureState,
        config: ChatRowSwipeConfig,
        elapsedCaptureMs: Long,
        captureId: String = "row-capture-1",
        rawTranscriptPreview: String? = null,
    ): ChatRowReleaseOutcome {
        val sign = directionSign(config.isRtl)
        return when (state.phase) {
            ChatRowSwipePhase.CALL_ME_ARMED -> {
                val settledLogical = WalkieFlowPolicy.CALL_ME_TRAY_WIDTH_DP
                ChatRowReleaseOutcome(
                    kind = ChatRowReleaseKind.SETTLED_CALL_ME_OPEN,
                    settledLogicalOffsetDp = settledLogical,
                    settledVisualOffsetXSignedDp = settledLogical * sign,
                )
            }
            ChatRowSwipePhase.EXPRESS_CANCEL_ZONE ->
                ChatRowReleaseOutcome(
                    kind = ChatRowReleaseKind.CANCELLED_IN_CANCEL_ZONE,
                    settledLogicalOffsetDp = 0,
                    settledVisualOffsetXSignedDp = 0,
                )
            ChatRowSwipePhase.EXPRESS_WALKIE_PTT ->
                finalizeWalkieRelease(config, elapsedCaptureMs, captureId, rawTranscriptPreview)
            ChatRowSwipePhase.EXPRESS_VIDEO_CIRCLE ->
                finalizeVideoCircleRelease(
                    config,
                    elapsedCaptureMs,
                    captureId,
                    rawTranscriptPreview,
                )
            ChatRowSwipePhase.TRIAGE_ARMED -> {
                val trayWidth =
                    if (config.isGuest) WalkieFlowPolicy.TRIAGE_GUEST_TRAY_WIDTH_DP
                    else WalkieFlowPolicy.TRIAGE_TRAY_WIDTH_DP
                val settledLogical = -trayWidth
                ChatRowReleaseOutcome(
                    kind = ChatRowReleaseKind.SETTLED_TRIAGE_OPEN,
                    settledLogicalOffsetDp = settledLogical,
                    settledVisualOffsetXSignedDp = settledLogical * sign,
                    revealedTriageActions = triageActionsForRow(config.isGuest),
                )
            }
            else ->
                ChatRowReleaseOutcome(
                    kind = ChatRowReleaseKind.DISMISSED_NOOP,
                    settledLogicalOffsetDp = 0,
                    settledVisualOffsetXSignedDp = 0,
                )
        }
    }

    private fun finalizeWalkieRelease(
        config: ChatRowSwipeConfig,
        elapsedCaptureMs: Long,
        captureId: String,
        rawTranscriptPreview: String?,
    ): ChatRowReleaseOutcome {
        if (elapsedCaptureMs < WalkieFlowPolicy.WALKIE_MIN_DURATION_MS) {
            return ChatRowReleaseOutcome(
                kind = ChatRowReleaseKind.DISCARDED_TOO_SHORT,
                settledLogicalOffsetDp = 0,
                settledVisualOffsetXSignedDp = 0,
            )
        }
        val clampedDuration = WalkieFlowPolicy.clampWalkieDurationMs(elapsedCaptureMs)
        val captions = buildCaptions(config, rawTranscriptPreview)
        return ChatRowReleaseOutcome(
            kind = ChatRowReleaseKind.COMMITTED_WALKIE_PTT,
            settledLogicalOffsetDp = 0,
            settledVisualOffsetXSignedDp = 0,
            committedCapture =
                CommittedExpressCapture(
                    captureId = captureId,
                    recipientThreadId = config.threadId,
                    threadKind = config.threadKind,
                    mode = ExpressCaptureMode.WALKIE_PTT,
                    durationMs = clampedDuration,
                    maxAllowedDurationMs = WalkieFlowPolicy.WALKIE_MAX_DURATION_MS,
                    transportRail = config.resolvedWalkieRail(),
                    appGroupSoundCompatible =
                        clampedDuration <= WalkieFlowPolicy.WALKIE_MAX_DURATION_MS,
                    captions = captions,
                    videoCropSpec = null,
                ),
        )
    }

    private fun finalizeVideoCircleRelease(
        config: ChatRowSwipeConfig,
        elapsedCaptureMs: Long,
        captureId: String,
        rawTranscriptPreview: String?,
    ): ChatRowReleaseOutcome {
        if (elapsedCaptureMs < WalkieFlowPolicy.VIDEO_CIRCLE_MIN_DURATION_MS) {
            return ChatRowReleaseOutcome(
                kind = ChatRowReleaseKind.DISCARDED_TOO_SHORT,
                settledLogicalOffsetDp = 0,
                settledVisualOffsetXSignedDp = 0,
            )
        }
        val clampedDuration = WalkieFlowPolicy.clampVideoCircleDurationMs(elapsedCaptureMs)
        val captions = buildCaptions(config, rawTranscriptPreview)
        return ChatRowReleaseOutcome(
            kind = ChatRowReleaseKind.COMMITTED_VIDEO_CIRCLE,
            settledLogicalOffsetDp = 0,
            settledVisualOffsetXSignedDp = 0,
            committedCapture =
                CommittedExpressCapture(
                    captureId = captureId,
                    recipientThreadId = config.threadId,
                    threadKind = config.threadKind,
                    mode = ExpressCaptureMode.VIDEO_CIRCLE,
                    durationMs = clampedDuration,
                    maxAllowedDurationMs = WalkieFlowPolicy.VIDEO_CIRCLE_MAX_DURATION_MS,
                    transportRail = null,
                    appGroupSoundCompatible = false,
                    captions = captions,
                    videoCropSpec = VideoCircleCropSpec(),
                ),
        )
    }

    private fun buildCaptions(
        config: ChatRowSwipeConfig,
        rawTranscriptPreview: String?,
    ): WalkieCaptionsMetadata {
        val cleanPreview =
            if (config.captionsEnabled)
                WalkieFlowPolicy.sanitizeCaptionPreview(rawTranscriptPreview)
            else ""
        return WalkieCaptionsMetadata(
            enabled = config.captionsEnabled,
            languageTag = if (config.captionsEnabled) config.captionLanguageTag else null,
            transcriptPreview = cleanPreview,
        )
    }
}
