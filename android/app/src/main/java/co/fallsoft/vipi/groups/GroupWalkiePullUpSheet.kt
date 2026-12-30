package co.fallsoft.vipi.groups

import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.WalkieAudioMath
import co.fallsoft.vipi.chat.WalkieAudioPipeline
import co.fallsoft.vipi.chat.WalkieSendState
import co.fallsoft.vipi.chat.animateOrJumpToItem
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.vipiPalette
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Pure gesture, reveal geometry, high-density studio waveform, and active-speaker policy for the
 * edge-to-edge recessed under-chat whole-group Walkie layer.
 */
internal object GroupWalkieInlinePolicy {
    const val EXPAND_DRAG_THRESHOLD_PX = -36f
    const val COLLAPSE_DRAG_THRESHOLD_PX = 48f
    const val COLLAPSED_LIP_HEIGHT_DP = 24f
    const val EXPANDED_HEIGHT_DP = 98f
    const val TOP_INNER_SHADOW_DP = 12f
    const val WAVEFORM_BAR_COUNT = 96
    const val PLAYHEAD_FRACTION = 0.72f
    const val HANDS_FREE_TAP_MAX_MS = 240L
    const val PULL_UP_HOLD_THRESHOLD_DP = 44f
    const val PULL_UP_HOLD_DWELL_MS = 200L
    const val AMPLITUDE_SAMPLE_INTERVAL_MS = 45L

    val playheadIndex: Int =
        ((WAVEFORM_BAR_COUNT - 1) * PLAYHEAD_FRACTION).toInt().coerceIn(0, WAVEFORM_BAR_COUNT - 1)

    fun shouldExpandOnDrag(deltaY: Float): Boolean = deltaY < EXPAND_DRAG_THRESHOLD_PX

    fun shouldCollapseOnDrag(deltaY: Float): Boolean = deltaY > COLLAPSE_DRAG_THRESHOLD_PX

    fun shouldAutoCollapseAfterScroll(
        hasBeenVisible: Boolean,
        isRecording: Boolean,
        itemVisible: Boolean,
        canScrollForward: Boolean,
    ): Boolean = hasBeenVisible && !isRecording && !itemVisible && canScrollForward

    fun computeExpansionScrollClipPx(
        itemOffset: Int,
        itemSize: Int,
        visibleBottom: Int,
        lastSeenItemSize: Int,
    ): Int {
        if (itemSize <= lastSeenItemSize) return 0
        return ((itemOffset + itemSize) - visibleBottom).coerceAtLeast(0)
    }

    fun resolveRevealHeightDp(
        expanded: Boolean,
        isRecording: Boolean,
        isEncrypting: Boolean,
        isIncomingPlaying: Boolean,
        pullUpTravelDp: Float,
    ): Float {
        if (expanded || isRecording || isEncrypting || isIncomingPlaying) return EXPANDED_HEIGHT_DP
        val safePull = if (pullUpTravelDp.isFinite()) pullUpTravelDp.coerceAtLeast(0f) else 0f
        return (COLLAPSED_LIP_HEIGHT_DP + safePull * 0.85f).coerceIn(
            COLLAPSED_LIP_HEIGHT_DP,
            EXPANDED_HEIGHT_DP,
        )
    }

    /** Quick tap (`< 240ms`) latches hands-free; hold `>= 240ms` or second tap sends on release. */
    fun shouldToggleHandsFreeOnRelease(
        startedHandsFree: Boolean,
        releasedNormally: Boolean,
        holdDurationMs: Long,
    ): Boolean =
        !startedHandsFree && releasedNormally && holdDurationMs in 0L until HANDS_FREE_TAP_MAX_MS

    /** Engages live Walkie inside a single bottom pull-up-and-hold gesture after dwell. */
    fun shouldActivateFromPullUpHold(
        pullUpDistanceDp: Float,
        holdElapsedMs: Long,
        isFingerDown: Boolean,
        isAlreadyRecording: Boolean,
        isEncrypting: Boolean,
    ): Boolean =
        isFingerDown &&
            !isAlreadyRecording &&
            !isEncrypting &&
            pullUpDistanceDp.isFinite() &&
            pullUpDistanceDp >= PULL_UP_HOLD_THRESHOLD_DP &&
            holdElapsedMs >= PULL_UP_HOLD_DWELL_MS

    fun formatBannerTimer(elapsedMs: Long): String = formatWalkieBannerTimer(elapsedMs)

    fun resolveSpeakerIndicator(
        isRecording: Boolean,
        isEncrypting: Boolean,
        activeSpeakerName: String? = null,
        elapsedMs: Long = 0L,
    ): String =
        resolveWalkieSpeakerIndicator(isRecording, isEncrypting, activeSpeakerName, elapsedMs)

    fun emptyAmplitudeHistory(barCount: Int = WAVEFORM_BAR_COUNT): List<Float> =
        List(barCount.coerceAtLeast(1)) { 0f }

    fun appendAmplitudeHistory(
        history: List<Float>,
        nextAmplitude: Float,
        barCount: Int = WAVEFORM_BAR_COUNT,
    ): List<Float> = appendWalkieAmplitudeHistory(history, nextAmplitude, barCount)

    fun resolveBannerWaveformBars(
        history: List<Float>,
        isRecording: Boolean,
        isEncrypting: Boolean,
        isIncomingPlaying: Boolean,
        phaseRad: Float,
        barCount: Int = WAVEFORM_BAR_COUNT,
    ): List<Float> =
        resolveWalkieBannerWaveformBars(
            history = history,
            isRecording = isRecording,
            isEncrypting = isEncrypting,
            isIncomingPlaying = isIncomingPlaying,
            phaseRad = phaseRad,
            barCount = barCount,
        )
}

/**
 * Shared state bridge connecting continuous bottom pull-up-and-hold gestures on the chat
 * `LazyColumn` to the recessed edge-to-edge under-chat Walkie layer.
 */
@Stable
internal class GroupWalkieInlineController {
    var expanded by mutableStateOf(false)
    var isRecording by mutableStateOf(false)
    var isEncrypting by mutableStateOf(false)
    var isFingerDown by mutableStateOf(false)
    var pullUpEngagedAtBottom by mutableStateOf(false)
    var pullUpTravelPx by mutableFloatStateOf(0f)
    var pullUpCrossedThresholdAtMs by mutableStateOf<Long?>(null)
    var pullUpHoldActive by mutableStateOf(false)

    private var pullUpStartHandler: (() -> Boolean)? = null
    private var pullUpReleaseHandler: ((committed: Boolean) -> Unit)? = null

    fun attach(onPullUpStart: () -> Boolean, onPullUpRelease: (committed: Boolean) -> Unit) {
        pullUpStartHandler = onPullUpStart
        pullUpReleaseHandler = onPullUpRelease
    }

    fun detach() {
        pullUpStartHandler = null
        pullUpReleaseHandler = null
    }

    fun resetPullUpTracking() {
        pullUpEngagedAtBottom = false
        pullUpTravelPx = 0f
        pullUpCrossedThresholdAtMs = null
    }

    fun onPointerDown() {
        isFingerDown = true
        resetPullUpTracking()
    }

    fun onPointerUp(committed: Boolean) {
        isFingerDown = false
        resetPullUpTracking()
        if (pullUpHoldActive) {
            pullUpHoldActive = false
            pullUpReleaseHandler?.invoke(committed)
        }
    }

    /** Tracks continuous upward travel once bottom overscroll begins, including expansion delta. */
    fun recordBottomPullUpScroll(
        consumedY: Float,
        availableY: Float,
        canScrollForward: Boolean,
        isBusy: Boolean,
        holdThresholdPx: Float,
        nowUptimeMs: Long,
    ) {
        if (!isFingerDown) return
        val totalDeltaY = consumedY + availableY
        if (!pullUpEngagedAtBottom) {
            if (!canScrollForward && availableY < 0f) {
                pullUpEngagedAtBottom = true
                pullUpTravelPx = -availableY
            }
        } else if (totalDeltaY != 0f) {
            pullUpTravelPx = (pullUpTravelPx - totalDeltaY).coerceAtLeast(0f)
            if (pullUpTravelPx == 0f) pullUpEngagedAtBottom = false
        }
        val armed = pullUpTravelPx >= holdThresholdPx && !isBusy && !pullUpHoldActive
        pullUpCrossedThresholdAtMs = if (armed) pullUpCrossedThresholdAtMs ?: nowUptimeMs else null
    }

    fun tryStartFromPullUpHold(): Boolean {
        expanded = true
        return pullUpStartHandler?.invoke() ?: false
    }
}

/**
 * Passively observes finger down/up across the timeline so pull-up-and-hold stays one continuous
 * gesture.
 */
internal fun Modifier.groupWalkiePullUpHoldPointer(
    controller: GroupWalkieInlineController,
    enabled: Boolean,
): Modifier =
    pointerInput(controller, enabled) {
        if (!enabled) return@pointerInput
        awaitPointerEventScope {
            var wasPressed = false
            try {
                while (true) {
                    val anyPressed =
                        awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed }
                    if (!wasPressed && anyPressed) controller.onPointerDown()
                    else if (wasPressed && !anyPressed) controller.onPointerUp(committed = true)
                    wasPressed = anyPressed
                }
            } finally {
                if (wasPressed || controller.pullUpHoldActive) {
                    controller.onPointerUp(committed = false)
                }
            }
        }
    }

/** Connects bottom overscroll / pull-up-and-hold on the group `LazyColumn` to the under-layer. */
@Composable
internal fun rememberGroupWalkieScrollConnection(
    list: LazyListState,
    enabled: Boolean,
    expanded: Boolean,
    isRecording: Boolean,
    motionEnabled: Boolean,
    onExpand: () -> Unit,
    onCollapse: () -> Unit,
    controller: GroupWalkieInlineController? = null,
): NestedScrollConnection {
    val view = LocalView.current
    val density = LocalDensity.current
    val holdThresholdPx by
        rememberUpdatedState(
            with(density) { GroupWalkieInlinePolicy.PULL_UP_HOLD_THRESHOLD_DP.dp.toPx() }
        )
    val latestExpanded by rememberUpdatedState(expanded)
    val latestRecording by rememberUpdatedState(isRecording)
    val latestEnabled by rememberUpdatedState(enabled)
    var pullUpAccum by remember { mutableFloatStateOf(0f) }
    var pullDownAccum by remember { mutableFloatStateOf(0f) }

    PullUpHoldDwellEffect(controller, enabled, latestRecording, density)
    WalkieUnderLayerScrollEffect(
        list = list,
        enabled = enabled,
        expanded = expanded,
        motionEnabled = motionEnabled,
        isRecording = { latestRecording },
        onCollapse = onCollapse,
    )

    return remember(list, controller) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (!latestEnabled || source != NestedScrollSource.UserInput) return Offset.Zero
                controller?.recordBottomPullUpScroll(
                    consumedY = consumed.y,
                    availableY = available.y,
                    canScrollForward = list.canScrollForward,
                    isBusy = latestRecording || controller.isEncrypting,
                    holdThresholdPx = holdThresholdPx,
                    nowUptimeMs = SystemClock.uptimeMillis(),
                )
                val (nextUp, nextDown) =
                    dispatchWalkieExpandCollapseScroll(
                        pullUpAccum = pullUpAccum,
                        pullDownAccum = pullDownAccum,
                        availableY = available.y,
                        expanded = latestExpanded,
                        isRecording = latestRecording || controller?.pullUpHoldActive == true,
                        canScrollForward = list.canScrollForward,
                        canScrollBackward = list.canScrollBackward,
                        onExpand = {
                            VipiHaptics.selectionTick(view)
                            onExpand()
                        },
                        onCollapse = {
                            VipiHaptics.selectionTick(view)
                            onCollapse()
                        },
                    )
                pullUpAccum = nextUp
                pullDownAccum = nextDown
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                pullUpAccum = 0f
                pullDownAccum = 0f
                controller?.resetPullUpTracking()
                return Velocity.Zero
            }
        }
    }
}

private fun dispatchWalkieExpandCollapseScroll(
    pullUpAccum: Float,
    pullDownAccum: Float,
    availableY: Float,
    expanded: Boolean,
    isRecording: Boolean,
    canScrollForward: Boolean,
    canScrollBackward: Boolean,
    onExpand: () -> Unit,
    onCollapse: () -> Unit,
): Pair<Float, Float> {
    if (!expanded && !canScrollForward && availableY < 0f) {
        val nextUp = pullUpAccum + availableY
        if (GroupWalkieInlinePolicy.shouldExpandOnDrag(nextUp)) {
            onExpand()
            return 0f to 0f
        }
        return nextUp to 0f
    }
    if (expanded && !isRecording && !canScrollBackward && availableY > 0f) {
        val nextDown = pullDownAccum + availableY
        if (GroupWalkieInlinePolicy.shouldCollapseOnDrag(nextDown)) {
            onCollapse()
            return 0f to 0f
        }
        return 0f to nextDown
    }
    return if (availableY != 0f) 0f to 0f else pullUpAccum to pullDownAccum
}

@Composable
private fun PullUpHoldDwellEffect(
    controller: GroupWalkieInlineController?,
    enabled: Boolean,
    isRecording: Boolean,
    density: androidx.compose.ui.unit.Density,
) {
    LaunchedEffect(
        controller,
        controller?.pullUpCrossedThresholdAtMs,
        controller?.isFingerDown,
        enabled,
    ) {
        val active = controller ?: return@LaunchedEffect
        val crossedAtMs = active.pullUpCrossedThresholdAtMs ?: return@LaunchedEffect
        if (!enabled || !active.isFingerDown || active.pullUpHoldActive) return@LaunchedEffect
        delay(GroupWalkieInlinePolicy.PULL_UP_HOLD_DWELL_MS)
        val elapsedMs = (SystemClock.uptimeMillis() - crossedAtMs).coerceAtLeast(0L)
        val pullUpDp = with(density) { active.pullUpTravelPx.toDp().value }
        if (
            GroupWalkieInlinePolicy.shouldActivateFromPullUpHold(
                pullUpDistanceDp = pullUpDp,
                holdElapsedMs = elapsedMs,
                isFingerDown = active.isFingerDown,
                isAlreadyRecording = active.isRecording || isRecording,
                isEncrypting = active.isEncrypting,
            ) && active.tryStartFromPullUpHold()
        ) {
            active.pullUpHoldActive = true
        }
    }
}

@Composable
private fun WalkieUnderLayerScrollEffect(
    list: LazyListState,
    enabled: Boolean,
    expanded: Boolean,
    motionEnabled: Boolean,
    isRecording: () -> Boolean,
    onCollapse: () -> Unit,
) {
    LaunchedEffect(expanded, enabled, list) {
        if (!enabled || !expanded) return@LaunchedEffect
        var wasAtBottom = false
        withFrameNanos {}
        if (!list.canScrollForward && list.layoutInfo.totalItemsCount > 0) {
            list.animateOrJumpToItem(
                (list.layoutInfo.totalItemsCount - 1).coerceAtLeast(0),
                motionEnabled = motionEnabled,
            )
            wasAtBottom = true
        }
        snapshotFlow { list.isScrollInProgress to list.canScrollForward }
            .distinctUntilChanged()
            .collect { (scrolling, canScrollForward) ->
                if (!canScrollForward) {
                    wasAtBottom = true
                } else if (
                    scrolling &&
                        GroupWalkieInlinePolicy.shouldAutoCollapseAfterScroll(
                            hasBeenVisible = wasAtBottom,
                            isRecording = isRecording(),
                            itemVisible = false,
                            canScrollForward = true,
                        )
                ) {
                    onCollapse()
                }
            }
    }
}

internal data class GroupWalkieUnderLayerHost(
    val chat: ChatSession,
    val session: GroupsSession,
    val group: GroupSnapshot,
    val repository: AttachmentRepository,
)

/**
 * Edge-to-edge recessed whole-group Walkie studio layer anchored flush beneath the chat timeline
 * directly above the footer (zero rounded corners, zero side margins, zero floating box chrome).
 */
@Composable
internal fun GroupWalkieUnderLayerSlot(
    host: GroupWalkieUnderLayerHost,
    expanded: Boolean,
    motionEnabled: Boolean,
    onExpand: () -> Unit,
    onRecordingChanged: (Boolean) -> Unit,
    onRevealHeightChanged: (Dp) -> Unit = {},
    controller: GroupWalkieInlineController? = null,
    activeSpeakerName: String? = null,
    modifier: Modifier = Modifier,
) {
    val chat = host.chat
    val session = host.session
    val group = host.group
    val repository = host.repository
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val pipeline = remember(scope) { WalkieAudioPipeline(scope) }
    var statusNotice by remember(group.id) { mutableStateOf<String?>(null) }
    var isHandsFree by remember(group.id) { mutableStateOf(false) }
    var amplitudeHistory by
        remember(group.id) { mutableStateOf(GroupWalkieInlinePolicy.emptyAmplitudeHistory()) }

    val isEncrypting = pipeline.state == WalkieSendState.ENCRYPTING
    val latestGroup by rememberUpdatedState(group)
    val latestSession by rememberUpdatedState(session)
    val latestChat by rememberUpdatedState(chat)
    val latestRepo by rememberUpdatedState(repository)
    val latestContext by rememberUpdatedState(context)

    val micLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) statusNotice = "Microphone permission required for walkie"
        }

    val commitWalkie: () -> Unit = {
        isHandsFree = false
        VipiHaptics.sendCommit(view)
        val activeGroup = latestGroup
        val activeChat = latestChat
        val ref = ConversationRef.Group(activeGroup.id)
        val langs =
            listOfNotNull(
                    activeChat.targetLanguage(ref),
                    activeChat.translationFor(ref)?.source,
                    Locale.getDefault().language,
                )
                .filter { it.isNotBlank() }
        pipeline.finishAndSendToGroup(
            session = latestSession,
            group = activeGroup,
            repository = latestRepo,
            workScope = activeChat.sessionMediaScope,
            onSent = { dur ->
                statusNotice = "Sent (${WalkieAudioMath.formatDurationSeconds(dur)})"
            },
            onError = { statusNotice = it },
            context = latestContext,
            candidateLanguageCodes = langs,
        )
    }

    val startCapture: () -> Boolean = {
        startGroupWalkieCapture(
            pipeline = pipeline,
            canSend = !latestChat.isGuest && latestChat.ready,
            context = latestContext,
            accountId = latestSession.account,
            groupId = latestGroup.id,
            view = view,
            requestPermission = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
            onLimitReached = commitWalkie,
            onNotice = { statusNotice = it },
            onResetHandsFree = {
                isHandsFree = false
                amplitudeHistory = GroupWalkieInlinePolicy.emptyAmplitudeHistory()
            },
        )
    }

    val latestStart by rememberUpdatedState(startCapture)
    val latestCommit by rememberUpdatedState(commitWalkie)
    BindGroupWalkieLifecycle(
        pipeline = pipeline,
        controller = controller,
        expanded = expanded,
        isEncrypting = isEncrypting,
        onRecordingChanged = onRecordingChanged,
        onPullUpStart = { latestStart() },
        onPullUpRelease = { committed ->
            if (!pipeline.isRecording) return@BindGroupWalkieLifecycle
            if (committed) latestCommit()
            else {
                isHandsFree = false
                pipeline.cancel()
                VipiHaptics.voiceDiscard(view)
            }
        },
        onResetCollapsed = {
            isHandsFree = false
            statusNotice = null
        },
        onSampleAmplitude = {
            amplitudeHistory =
                if (!pipeline.isRecording) GroupWalkieInlinePolicy.emptyAmplitudeHistory()
                else
                    GroupWalkieInlinePolicy.appendAmplitudeHistory(
                        amplitudeHistory,
                        pipeline.liveAmplitude,
                    )
        },
    )

    val incomingPlaying =
        !pipeline.isRecording && !isEncrypting && !activeSpeakerName.isNullOrBlank()
    val statusLine =
        statusNotice
            ?: GroupWalkieInlinePolicy.resolveSpeakerIndicator(
                isRecording = pipeline.isRecording,
                isEncrypting = isEncrypting,
                activeSpeakerName = activeSpeakerName,
                elapsedMs = pipeline.elapsedMs,
            )

    val showExpandedStage = expanded || pipeline.isRecording || isEncrypting || incomingPlaying
    val (revealHeightDp, isLivePeeling) =
        rememberWalkieRevealHeightDp(
            controller = controller,
            showExpandedStage = showExpandedStage,
            expanded = expanded,
            isRecording = pipeline.isRecording,
            isEncrypting = isEncrypting,
            isIncomingPlaying = incomingPlaying,
            motionEnabled = motionEnabled,
            onRevealHeightChanged = onRevealHeightChanged,
        )

    val colors =
        resolveWalkieBannerColors(
            palette = vipiPalette(),
            isRecording = pipeline.isRecording,
            isEncrypting = isEncrypting,
            isIncomingPlaying = incomingPlaying,
        )
    val surfaceColor by
        animateColorAsState(
            targetValue = colors.background,
            animationSpec = if (motionEnabled) tween(220) else snap(),
            label = "group-walkie-surface-tint",
        )

    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier =
            modifier
                .fillMaxWidth()
                .height(revealHeightDp)
                .background(surfaceColor)
                .recessedInnerShadow(
                    topShadowAlpha = colors.topShadowAlpha,
                    topCreaseColor = colors.topCreaseColor,
                    bottomHighlightColor = colors.bottomHighlightColor,
                )
                .testTag("group-walkie-inline-container"),
    ) {
        if (!showExpandedStage) {
            GroupWalkieCollapsedLip(
                groupTitle = group.title,
                inkColor = colors.idleInk,
                isPeeling = isLivePeeling,
                onExpand = {
                    VipiHaptics.selectionTick(view)
                    onExpand()
                },
            )
        } else {
            GroupWalkieStudioStage(
                state =
                    WalkieStudioStageState(
                        isRecording = pipeline.isRecording,
                        isHandsFree = isHandsFree,
                        isEncrypting = isEncrypting,
                        isIncomingPlaying = incomingPlaying,
                        elapsedMs = pipeline.elapsedMs,
                        statusLine = statusLine,
                        amplitudeHistory = amplitudeHistory,
                        motionEnabled = motionEnabled,
                        groupTitle = group.title,
                    ),
                colors = colors,
                onBannerPressDown = {
                    when {
                        isEncrypting -> null
                        pipeline.isRecording && isHandsFree -> true
                        pipeline.isRecording -> null
                        startCapture() -> false
                        else -> null
                    }
                },
                onBannerPressUp = { startedHandsFree, releasedNormally, holdDurationMs ->
                    handleWalkieBannerPressUp(
                        pipeline = pipeline,
                        startedHandsFree = startedHandsFree,
                        releasedNormally = releasedNormally,
                        holdDurationMs = holdDurationMs,
                        view = view,
                        onEnterHandsFree = { isHandsFree = true },
                        onResetHandsFree = { isHandsFree = false },
                        onCommit = commitWalkie,
                    )
                },
            )
        }
    }
}

private fun startGroupWalkieCapture(
    pipeline: WalkieAudioPipeline,
    canSend: Boolean,
    context: android.content.Context,
    accountId: java.util.UUID,
    groupId: java.util.UUID,
    view: android.view.View,
    requestPermission: () -> Unit,
    onLimitReached: () -> Unit,
    onNotice: (String?) -> Unit,
    onResetHandsFree: () -> Unit,
): Boolean {
    if (pipeline.isRecording || pipeline.state == WalkieSendState.ENCRYPTING) return false
    if (!canSend) {
        onNotice("Connect before sending a walkie")
        return false
    }
    val hasMic =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    if (!hasMic) {
        requestPermission()
        return false
    }
    val started =
        pipeline.startRecording(
            context = context,
            accountId = accountId,
            targetKey = "group:$groupId",
            onLimitReached = onLimitReached,
            onFailure = {
                onResetHandsFree()
                onNotice(it)
            },
        )
    if (started) {
        onResetHandsFree()
        VipiHaptics.voiceRecordStart(view)
        onNotice(null)
    }
    return started
}

@Composable
private fun BindGroupWalkieLifecycle(
    pipeline: WalkieAudioPipeline,
    controller: GroupWalkieInlineController?,
    expanded: Boolean,
    isEncrypting: Boolean,
    onRecordingChanged: (Boolean) -> Unit,
    onPullUpStart: () -> Boolean,
    onPullUpRelease: (committed: Boolean) -> Unit,
    onResetCollapsed: () -> Unit,
    onSampleAmplitude: () -> Unit,
) {
    DisposableEffect(pipeline, controller) {
        controller?.attach(onPullUpStart, onPullUpRelease)
        onDispose {
            controller?.detach()
            controller?.isRecording = false
            controller?.isEncrypting = false
            onRecordingChanged(false)
            pipeline.cancel()
        }
    }
    LaunchedEffect(pipeline.isRecording, isEncrypting) {
        controller?.isRecording = pipeline.isRecording
        controller?.isEncrypting = isEncrypting
        onRecordingChanged(pipeline.isRecording)
    }
    LaunchedEffect(pipeline.isRecording) {
        onSampleAmplitude()
        while (pipeline.isRecording) {
            delay(GroupWalkieInlinePolicy.AMPLITUDE_SAMPLE_INTERVAL_MS)
            onSampleAmplitude()
        }
    }
    LaunchedEffect(expanded) {
        if (!expanded) {
            if (pipeline.isRecording) {
                pipeline.cancel()
                controller?.isRecording = false
                onRecordingChanged(false)
            }
            onResetCollapsed()
        }
    }
}
