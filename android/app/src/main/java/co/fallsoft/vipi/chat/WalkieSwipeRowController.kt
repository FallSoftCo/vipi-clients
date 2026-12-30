package co.fallsoft.vipi.chat

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import co.fallsoft.vipi.walkieflow.CaptureCommitStatus
import co.fallsoft.vipi.walkieflow.ChatRowGestureState
import co.fallsoft.vipi.walkieflow.ChatRowReleaseKind
import co.fallsoft.vipi.walkieflow.ChatRowReleaseOutcome
import co.fallsoft.vipi.walkieflow.ChatRowSwipeConfig
import co.fallsoft.vipi.walkieflow.ChatRowSwipeEngine
import co.fallsoft.vipi.walkieflow.ChatRowSwipePhase
import co.fallsoft.vipi.walkieflow.ChatThreadKind
import co.fallsoft.vipi.walkieflow.CommittedExpressCapture
import co.fallsoft.vipi.walkieflow.ExpressCaptureMode
import co.fallsoft.vipi.walkieflow.SwipeDirectionLock
import co.fallsoft.vipi.walkieflow.TriageActionKind
import co.fallsoft.vipi.walkieflow.WalkieFlowSessionState
import kotlin.math.PI
import kotlin.math.sin

/** Semantic haptic cue emitted by [WalkieSwipeRowController] on detent crossings and releases. */
enum class WalkieRowHapticCue {
    CALL_ME_ARM,
    WALKIE_START,
    VIDEO_CIRCLE_LOCK,
    CANCEL_ZONE_WARN,
    TRIAGE_ARM,
    CAPTURE_COMMIT,
}

/**
 * Deterministic countdown & ring progress snapshot for Walkie PTT (`<= 30s`) and Video Circle (`<=
 * 15s`).
 */
data class ExpressCaptureCountdown(
    val mode: ExpressCaptureMode,
    val elapsedMs: Long,
    val maxDurationMs: Long,
    val remainingMs: Long,
    val remainingSecondsCeil: Int,
    val progressFraction: Float,
    val formattedElapsed: String,
    val formattedMax: String,
    val shouldAutoCommit: Boolean,
)

/** Immutable per-row UI configuration for [WalkieSwipeChatRow]. */
data class WalkieSwipeRowUiState(
    val threadId: String,
    val displayName: String,
    val threadKind: ChatThreadKind = ChatThreadKind.DIRECT,
    val isTrusted: Boolean = true,
    val isGuest: Boolean = false,
    val isPinned: Boolean = false,
    val isMuted: Boolean = false,
    val isArchived: Boolean = false,
    val isUnread: Boolean = false,
    val captionsEnabled: Boolean = true,
    val captionLanguageTag: String? = null,
    val liveAudioLevel: Float = 0.62f,
    val recordedElapsedMs: Long? = null,
    val selectionMode: Boolean = false,
    val allowSystemEdgeGuard: Boolean = true,
    val supportsCallMe: Boolean = (threadKind == ChatThreadKind.DIRECT && isTrusted && !isGuest),
) {
    fun toSwipeConfig(isRtl: Boolean, reduceMotion: Boolean): ChatRowSwipeConfig =
        ChatRowSwipeConfig(
            threadId = threadId,
            threadKind = threadKind,
            isRtl = isRtl,
            isTrusted = isTrusted,
            isGuest = isGuest,
            isPinned = isPinned,
            isMuted = isMuted,
            isArchived = isArchived,
            isUnread = isUnread,
            isIosPlatform = false,
            hasPtChannelEntitlement = false,
            captionsEnabled = captionsEnabled,
            captionLanguageTag = captionLanguageTag,
            allowSystemEdgeGuard = allowSystemEdgeGuard,
            reduceMotion = reduceMotion,
            supportsCallMe = supportsCallMe,
        )
}

/** Action callbacks emitted by [WalkieSwipeChatRow]. */
data class WalkieSwipeRowActions(
    val onOpenThread: () -> Unit = {},
    val onCallMeTap: () -> Unit = {},
    val onExpressCommitted: (CommittedExpressCapture) -> Unit = {},
    val onExpressCancelled: () -> Unit = {},
    val onQuickWalkieAction: () -> Unit = {},
    val onQuickVideoCircleAction: () -> Unit = {},
    val onTriageAction: (TriageActionKind) -> Unit = {},
)

/**
 * Deterministic morphing-circle & avatar audio-pulse geometry for Floor `0` inline Walkie PTT
 * (`48..132dp`) and zero-reflow floating Circular Video Circle (`>= 132dp`, `172dp` diameter).
 */
data class WalkieMorphingCircleVisualState(
    val showWalkieAvatarPulse: Boolean,
    val avatarPulseScale: Float,
    val avatarPulseAlpha: Float,
    val showMorphingVideoCircle: Boolean,
    val morphFraction: Float,
    val circleDiameterDp: Float,
    val anchorCenterXDp: Float,
    val verticalLayoutHeightDeltaDp: Int,
    val recipientFirstName: String,
    val recipientInitials: String,
    val previewHorizontalOffsetDp: Float = 0f,
    val previewVerticalOffsetDp: Float = 0f,
)

/** Pure timer & waveform geometry helpers shared by Compose rendering and JVM unit tests. */
object WalkieSwipeRowMath {
    const val WAVEFORM_BAR_COUNT = 12
    const val AVATAR_RESTING_DIAMETER_DP = 52f
    const val AVATAR_RESTING_CENTER_X_DP = 42f
    const val VIDEO_CIRCLE_DIAMETER_DP = 172f
    const val VIDEO_CIRCLE_EXPANDED_CENTER_X_DP = 112f
    const val MORPH_PRE_ESCALATION_START_DP = 92

    /**
     * Full-screen swipe-to-record circular preview is ALWAYS dead-center (`(0f, 0f)` offset from
     * `Alignment.Center`), independent of row horizontal drag offset or asymmetric screen insets.
     */
    fun resolveCenteredPreviewOffsetDp(
        logicalDragOffsetDp: Int,
        startInsetDp: Float = 0f,
        endInsetDp: Float = 0f,
    ): Pair<Float, Float> = 0f to 0f

    fun computeMorphingVisualState(
        phase: ChatRowSwipePhase,
        logicalOffsetDp: Int,
        activeMode: ExpressCaptureMode?,
        audioLevel: Float,
        elapsedMs: Long,
        reduceMotion: Boolean,
        displayName: String,
        supportsCallMe: Boolean = false,
    ): WalkieMorphingCircleVisualState {
        val walkieDetent =
            if (supportsCallMe)
                co.fallsoft.vipi.walkieflow.WalkieFlowPolicy.CALL_ME_WALKIE_DETENT_DP
            else co.fallsoft.vipi.walkieflow.WalkieFlowPolicy.WALKIE_DETENT_DP
        val clampedAudio = audioLevel.coerceIn(0f, 1f)
        val showPulse =
            phase == ChatRowSwipePhase.EXPRESS_WALKIE_PTT && logicalOffsetDp >= walkieDetent
        val pulseWave =
            if (reduceMotion) 0.5f
            else (sin(elapsedMs.coerceAtLeast(0L).toDouble() / 130.0) * 0.5 + 0.5).toFloat()
        val pulseScale =
            if (!showPulse) 1f
            else if (reduceMotion) 1f + 0.16f * clampedAudio
            else 1f + clampedAudio * (0.12f + 0.20f * pulseWave)
        val pulseAlpha =
            if (showPulse) (0.20f + 0.44f * clampedAudio).coerceIn(0.18f, 0.68f) else 0f

        val videoDetent =
            if (supportsCallMe)
                co.fallsoft.vipi.walkieflow.WalkieFlowPolicy.CALL_ME_VIDEO_CIRCLE_DETENT_DP
            else co.fallsoft.vipi.walkieflow.WalkieFlowPolicy.VIDEO_CIRCLE_DETENT_DP
        val videoCancel =
            if (supportsCallMe)
                co.fallsoft.vipi.walkieflow.WalkieFlowPolicy
                    .CALL_ME_VIDEO_CIRCLE_CANCEL_HYSTERESIS_DP
            else co.fallsoft.vipi.walkieflow.WalkieFlowPolicy.VIDEO_CIRCLE_CANCEL_HYSTERESIS_DP
        val preEscalationStart = if (supportsCallMe) 148 else MORPH_PRE_ESCALATION_START_DP
        val morph =
            when (phase) {
                ChatRowSwipePhase.EXPRESS_VIDEO_CIRCLE -> {
                    if (logicalOffsetDp >= videoDetent) 1f
                    else {
                        val span = (videoDetent - videoCancel).coerceAtLeast(1).toFloat()
                        val t = ((logicalOffsetDp - videoCancel).toFloat() / span).coerceIn(0f, 1f)
                        0.62f + 0.38f * t
                    }
                }
                ChatRowSwipePhase.EXPRESS_WALKIE_PTT -> {
                    if (logicalOffsetDp <= preEscalationStart) 0f
                    else {
                        val span = (videoDetent - preEscalationStart).coerceAtLeast(1).toFloat()
                        val t =
                            ((logicalOffsetDp - preEscalationStart).toFloat() / span).coerceIn(
                                0f,
                                1f,
                            )
                        0.38f * t
                    }
                }
                ChatRowSwipePhase.EXPRESS_CANCEL_ZONE -> {
                    if (activeMode == ExpressCaptureMode.VIDEO_CIRCLE) {
                        val t =
                            (logicalOffsetDp.coerceAtLeast(0).toFloat() / videoCancel.toFloat())
                                .coerceIn(0f, 1f)
                        0.34f * t
                    } else {
                        0f
                    }
                }
                else -> 0f
            }

        val showCircle = phase == ChatRowSwipePhase.EXPRESS_VIDEO_CIRCLE || morph >= 0.08f
        val diameter =
            AVATAR_RESTING_DIAMETER_DP +
                (VIDEO_CIRCLE_DIAMETER_DP - AVATAR_RESTING_DIAMETER_DP) * morph
        val centerX =
            AVATAR_RESTING_CENTER_X_DP +
                (VIDEO_CIRCLE_EXPANDED_CENTER_X_DP - AVATAR_RESTING_CENTER_X_DP) * morph

        val cleanName = displayName.trim().ifEmpty { "Friend" }
        val parts = cleanName.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val firstName = parts.firstOrNull() ?: cleanName
        val initials =
            parts
                .take(2)
                .mapNotNull { it.firstOrNull()?.uppercaseChar() }
                .joinToString("")
                .ifEmpty { "?" }

        val (previewOffsetX, previewOffsetY) =
            resolveCenteredPreviewOffsetDp(logicalDragOffsetDp = logicalOffsetDp)
        return WalkieMorphingCircleVisualState(
            showWalkieAvatarPulse = showPulse,
            avatarPulseScale = pulseScale,
            avatarPulseAlpha = pulseAlpha,
            showMorphingVideoCircle = showCircle,
            morphFraction = morph,
            circleDiameterDp = diameter,
            anchorCenterXDp = centerX,
            verticalLayoutHeightDeltaDp = 0,
            recipientFirstName = firstName,
            recipientInitials = initials,
            previewHorizontalOffsetDp = previewOffsetX,
            previewVerticalOffsetDp = previewOffsetY,
        )
    }

    fun computeCountdown(
        mode: ExpressCaptureMode,
        startedAtMs: Long,
        nowMs: Long,
    ): ExpressCaptureCountdown {
        val maxMs = mode.maxDurationMs
        val elapsed = (nowMs - startedAtMs).coerceIn(0L, maxMs)
        val remaining = (maxMs - elapsed).coerceAtLeast(0L)
        val remainingSec = ((remaining + 999L) / 1_000L).toInt()
        val progress = (elapsed.toFloat() / maxMs.toFloat()).coerceIn(0f, 1f)
        return ExpressCaptureCountdown(
            mode = mode,
            elapsedMs = elapsed,
            maxDurationMs = maxMs,
            remainingMs = remaining,
            remainingSecondsCeil = remainingSec,
            progressFraction = progress,
            formattedElapsed = formatDurationClock(elapsed),
            formattedMax = formatDurationClock(maxMs),
            shouldAutoCommit = (nowMs - startedAtMs) >= maxMs,
        )
    }

    fun formatDurationClock(durationMs: Long): String {
        val totalSeconds = (durationMs.coerceAtLeast(0L) / 1_000L).toInt()
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        return "%d:%02d".format(java.util.Locale.ROOT, minutes, seconds)
    }

    fun computeWaveformBars(
        elapsedMs: Long,
        audioLevel: Float,
        reduceMotion: Boolean,
    ): List<Float> {
        val clampedLevel = audioLevel.coerceIn(0f, 1f)
        val phaseRad = if (reduceMotion) 0.85 else (elapsedMs.coerceAtLeast(0L).toDouble() / 160.0)
        return List(WAVEFORM_BAR_COUNT) { idx ->
            val wave = sin(phaseRad + idx * (PI / 3.4)) * 0.5 + 0.5
            val envelope = sin(((idx + 1).toDouble() / (WAVEFORM_BAR_COUNT + 1)) * PI)
            val raw = 0.18 + (0.82 * clampedLevel * (0.35 + 0.65 * wave) * (0.55 + 0.45 * envelope))
            raw.toFloat().coerceIn(0.18f, 1.0f)
        }
    }
}

/**
 * Deterministic per-row Floor `0` swipe & capture controller wrapping [ChatRowSwipeEngine] and
 * [WalkieFlowSessionState]. Enforces leading-edge OS back-gesture protection, RTL mirroring,
 * hysteresis cancel thresholds (`32dp` Walkie / `88dp` Video Circle), single-owner capture
 * preemption across pinned rows, and hard `<= 15s` Video Circle / `<= 30s` Walkie auto-commit.
 */
@Stable
class WalkieSwipeRowController(
    val sessionState: WalkieFlowSessionState = WalkieFlowSessionState()
) {
    var gestureState by mutableStateOf(ChatRowSwipeEngine.initialState())
        private set

    var isDragging by mutableStateOf(false)
        private set

    var settledLogicalOffsetDp by mutableIntStateOf(0)
        private set

    private var dragStartSettledLogicalOffsetDp = 0

    var startXInRowDp by mutableIntStateOf(100)
        private set

    var rowWidthDp by mutableIntStateOf(375)
        private set

    var captureNowMs by mutableLongStateOf(0L)
        private set

    var lastHapticCue by mutableStateOf<WalkieRowHapticCue?>(null)
        private set

    var lastReleaseOutcome by mutableStateOf<ChatRowReleaseOutcome?>(null)
        private set

    fun activeCaptureFor(threadId: String) =
        sessionState.activeCapture?.takeIf { it.boundThreadId == threadId.trim() }

    fun activeCountdownFor(threadId: String): ExpressCaptureCountdown? {
        val active = activeCaptureFor(threadId) ?: return null
        return WalkieSwipeRowMath.computeCountdown(
            mode = active.mode,
            startedAtMs = active.startedAtMs,
            nowMs = captureNowMs,
        )
    }

    fun currentVisualTranslationDp(isRtl: Boolean): Int {
        val sign = ChatRowSwipeEngine.directionSign(isRtl)
        return if (isDragging) gestureState.visualTranslationXSignedDp
        else settledLogicalOffsetDp * sign
    }

    fun currentLogicalOffsetDp(): Int =
        if (isDragging) gestureState.logicalOffsetDp else settledLogicalOffsetDp

    fun closeSettledTray() {
        isDragging = false
        settledLogicalOffsetDp = 0
        gestureState = ChatRowSwipeEngine.initialState()
    }

    fun onDragBegan(
        config: ChatRowSwipeConfig,
        startXInRowDp: Int,
        rowWidthDp: Int,
        nowMs: Long,
        selectionMode: Boolean = false,
    ): Boolean {
        if (selectionMode) {
            closeSettledTray()
            return false
        }
        this.startXInRowDp = startXInRowDp
        this.rowWidthDp = rowWidthDp.coerceAtLeast(1)
        this.captureNowMs = nowMs
        this.lastHapticCue = null
        this.dragStartSettledLogicalOffsetDp = settledLogicalOffsetDp
        this.isDragging = true
        this.gestureState = ChatRowSwipeEngine.initialState()
        return true
    }

    fun onDragDelta(
        config: ChatRowSwipeConfig,
        rawDxDp: Int,
        rawDyDp: Int,
        nowMs: Long,
    ): WalkieRowHapticCue? {
        if (!isDragging) return null
        captureNowMs = nowMs
        val previousPhase = gestureState.phase
        val effectiveRawDx =
            if (dragStartSettledLogicalOffsetDp != 0) {
                rawDxDp +
                    dragStartSettledLogicalOffsetDp * ChatRowSwipeEngine.directionSign(config.isRtl)
            } else {
                rawDxDp
            }
        val next =
            ChatRowSwipeEngine.onDragStep(
                state = gestureState,
                config = config,
                rawDxDp = effectiveRawDx,
                rawDyDp = rawDyDp,
                startXInRowDp = startXInRowDp,
                rowWidthDp = rowWidthDp,
            )
        gestureState = next
        return syncSessionAndHaptics(previousPhase, next, config, nowMs)
    }

    private fun syncSessionAndHaptics(
        previousPhase: ChatRowSwipePhase,
        next: ChatRowGestureState,
        config: ChatRowSwipeConfig,
        nowMs: Long,
    ): WalkieRowHapticCue? {
        var cue: WalkieRowHapticCue? = null
        when (next.phase) {
            ChatRowSwipePhase.CALL_ME_ARMED -> {
                if (previousPhase != ChatRowSwipePhase.CALL_ME_ARMED && !config.reduceMotion) {
                    cue = WalkieRowHapticCue.CALL_ME_ARM
                }
            }
            ChatRowSwipePhase.EXPRESS_WALKIE_PTT -> {
                if (activeCaptureFor(config.threadId) == null) {
                    sessionState.startCapture(config, ExpressCaptureMode.WALKIE_PTT, nowMs)
                }
                if (previousPhase != ChatRowSwipePhase.EXPRESS_WALKIE_PTT && !config.reduceMotion) {
                    cue = WalkieRowHapticCue.WALKIE_START
                }
            }
            ChatRowSwipePhase.EXPRESS_VIDEO_CIRCLE -> {
                val active = activeCaptureFor(config.threadId)
                if (active == null) {
                    sessionState.startCapture(config, ExpressCaptureMode.VIDEO_CIRCLE, nowMs)
                } else if (active.mode != ExpressCaptureMode.VIDEO_CIRCLE) {
                    sessionState.escalateActiveToVideoCircle(config.threadId, nowMs)
                }
                if (
                    previousPhase != ChatRowSwipePhase.EXPRESS_VIDEO_CIRCLE && !config.reduceMotion
                ) {
                    cue = WalkieRowHapticCue.VIDEO_CIRCLE_LOCK
                }
            }
            ChatRowSwipePhase.EXPRESS_CANCEL_ZONE -> {
                if (
                    previousPhase != ChatRowSwipePhase.EXPRESS_CANCEL_ZONE && !config.reduceMotion
                ) {
                    cue = WalkieRowHapticCue.CANCEL_ZONE_WARN
                }
            }
            ChatRowSwipePhase.TRIAGE_ARMED -> {
                if (previousPhase != ChatRowSwipePhase.TRIAGE_ARMED && !config.reduceMotion) {
                    cue = WalkieRowHapticCue.TRIAGE_ARM
                }
            }
            else -> Unit
        }
        lastHapticCue = cue
        return cue
    }

    /**
     * Advances the live capture clock and enforces the hard `<= 15s` Video Circle / `<= 30s` Walkie
     * PTT ceiling by auto-committing immediately once `elapsedMs >= maxDurationMs`.
     */
    fun onTimerTick(config: ChatRowSwipeConfig, nowMs: Long): ChatRowReleaseOutcome? {
        captureNowMs = nowMs
        val active = activeCaptureFor(config.threadId) ?: return null
        val countdown =
            WalkieSwipeRowMath.computeCountdown(
                mode = active.mode,
                startedAtMs = active.startedAtMs,
                nowMs = nowMs,
            )
        if (!countdown.shouldAutoCommit || gestureState.isInCancelZone) return null
        return finalizeExpressCommit(config, nowMs)
    }

    fun onDragEnded(config: ChatRowSwipeConfig, nowMs: Long): ChatRowReleaseOutcome {
        if (!isDragging) {
            return ChatRowReleaseOutcome(
                kind = ChatRowReleaseKind.DISMISSED_NOOP,
                settledLogicalOffsetDp = settledLogicalOffsetDp,
                settledVisualOffsetXSignedDp =
                    settledLogicalOffsetDp * ChatRowSwipeEngine.directionSign(config.isRtl),
            )
        }
        captureNowMs = nowMs
        return when (gestureState.phase) {
            ChatRowSwipePhase.CALL_ME_ARMED -> {
                val outcome =
                    ChatRowSwipeEngine.onGestureRelease(
                        state = gestureState,
                        config = config,
                        elapsedCaptureMs = 0L,
                    )
                isDragging = false
                dragStartSettledLogicalOffsetDp = 0
                settledLogicalOffsetDp = outcome.settledLogicalOffsetDp
                gestureState =
                    gestureState.copy(
                        phase = ChatRowSwipePhase.CALL_ME_ARMED,
                        logicalOffsetDp = outcome.settledLogicalOffsetDp,
                        visualTranslationXSignedDp = outcome.settledVisualOffsetXSignedDp,
                        emitsDetentHaptic = false,
                    )
                lastReleaseOutcome = outcome
                outcome
            }
            ChatRowSwipePhase.EXPRESS_CANCEL_ZONE -> {
                sessionState.cancelActiveCapture()
                resetGestureToIdle()
                ChatRowReleaseOutcome(
                        kind = ChatRowReleaseKind.CANCELLED_IN_CANCEL_ZONE,
                        settledLogicalOffsetDp = 0,
                        settledVisualOffsetXSignedDp = 0,
                    )
                    .also { lastReleaseOutcome = it }
            }
            ChatRowSwipePhase.EXPRESS_WALKIE_PTT,
            ChatRowSwipePhase.EXPRESS_VIDEO_CIRCLE -> finalizeExpressCommit(config, nowMs)
            ChatRowSwipePhase.TRIAGE_ARMED -> {
                val outcome =
                    ChatRowSwipeEngine.onGestureRelease(
                        state = gestureState,
                        config = config,
                        elapsedCaptureMs = 0L,
                    )
                isDragging = false
                settledLogicalOffsetDp = outcome.settledLogicalOffsetDp
                gestureState =
                    gestureState.copy(
                        phase = ChatRowSwipePhase.TRIAGE_SETTLED_OPEN,
                        logicalOffsetDp = outcome.settledLogicalOffsetDp,
                        visualTranslationXSignedDp = outcome.settledVisualOffsetXSignedDp,
                        emitsDetentHaptic = false,
                    )
                lastReleaseOutcome = outcome
                outcome
            }
            else -> {
                if (activeCaptureFor(config.threadId) != null) {
                    sessionState.cancelActiveCapture()
                }
                if (
                    gestureState.directionLock == SwipeDirectionLock.UNLOCKED &&
                        dragStartSettledLogicalOffsetDp != 0
                ) {
                    isDragging = false
                    dragStartSettledLogicalOffsetDp = 0
                    return ChatRowReleaseOutcome(
                        kind = ChatRowReleaseKind.DISMISSED_NOOP,
                        settledLogicalOffsetDp = settledLogicalOffsetDp,
                        settledVisualOffsetXSignedDp =
                            settledLogicalOffsetDp * ChatRowSwipeEngine.directionSign(config.isRtl),
                    )
                }
                resetGestureToIdle()
                ChatRowReleaseOutcome(
                        kind = ChatRowReleaseKind.DISMISSED_NOOP,
                        settledLogicalOffsetDp = 0,
                        settledVisualOffsetXSignedDp = 0,
                    )
                    .also { lastReleaseOutcome = it }
            }
        }
    }

    fun onDragCancelled(threadId: String) {
        if (activeCaptureFor(threadId) != null) {
            sessionState.cancelActiveCapture()
        }
        resetGestureToIdle()
    }

    private fun finalizeExpressCommit(
        config: ChatRowSwipeConfig,
        nowMs: Long,
    ): ChatRowReleaseOutcome {
        val commit =
            sessionState.commitActiveCapture(expectedThreadId = config.threadId, nowMs = nowMs)
        resetGestureToIdle()
        val outcome =
            when (commit.status) {
                CaptureCommitStatus.COMMITTED -> {
                    val payload = commit.committedCapture!!
                    val kind =
                        if (payload.mode == ExpressCaptureMode.VIDEO_CIRCLE) {
                            ChatRowReleaseKind.COMMITTED_VIDEO_CIRCLE
                        } else {
                            ChatRowReleaseKind.COMMITTED_WALKIE_PTT
                        }
                    if (!config.reduceMotion) {
                        lastHapticCue = WalkieRowHapticCue.CAPTURE_COMMIT
                    }
                    ChatRowReleaseOutcome(
                        kind = kind,
                        settledLogicalOffsetDp = 0,
                        settledVisualOffsetXSignedDp = 0,
                        committedCapture = payload,
                    )
                }
                CaptureCommitStatus.DISCARDED_TOO_SHORT ->
                    ChatRowReleaseOutcome(
                        kind = ChatRowReleaseKind.DISCARDED_TOO_SHORT,
                        settledLogicalOffsetDp = 0,
                        settledVisualOffsetXSignedDp = 0,
                    )
                else ->
                    ChatRowReleaseOutcome(
                        kind = ChatRowReleaseKind.DISMISSED_NOOP,
                        settledLogicalOffsetDp = 0,
                        settledVisualOffsetXSignedDp = 0,
                    )
            }
        lastReleaseOutcome = outcome
        return outcome
    }

    private fun resetGestureToIdle() {
        isDragging = false
        dragStartSettledLogicalOffsetDp = 0
        settledLogicalOffsetDp = 0
        gestureState = ChatRowSwipeEngine.initialState()
    }
}
