package co.fallsoft.vipi.chat

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PhoneCallback
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import co.fallsoft.vipi.R
import co.fallsoft.vipi.media.LocalSwipeExclusionRegistry
import co.fallsoft.vipi.media.SwipeExclusionRegistry
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.VipiPalette
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiDestructiveTextColor
import co.fallsoft.vipi.ui.vipiPalette
import co.fallsoft.vipi.walkieflow.ChatRowReleaseKind
import co.fallsoft.vipi.walkieflow.ChatRowReleaseOutcome
import co.fallsoft.vipi.walkieflow.ChatRowSwipeConfig
import co.fallsoft.vipi.walkieflow.ChatRowSwipePhase
import co.fallsoft.vipi.walkieflow.SwipeDirectionLock
import co.fallsoft.vipi.walkieflow.TriageActionKind
import co.fallsoft.vipi.walkieflow.WalkieFlowPolicy
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/**
 * Floor `0` Chat List row wrapper providing split horizontal swipe physics with **ZERO vertical
 * list reflow**:
 * - Short leading pull (`48–132dp`, Walkie PTT): Smooth inline waveform + timer behind the slid row
 *   plus a warm live audio-level pulse ring around the row's circular avatar.
 * - Deep leading pull (`>= 132dp`, Video Circle `<= 15s`): Floating `172dp` morphing-circle camera
 *   viewfinder expanding directly from the row's circular avatar position (`0dp` vertical row
 *   height change!), ringed by a crisp `15s` radial progress arc and `→ Recipient` mini-avatar
 *   badge at the bottom edge of the ring.
 * - Trailing swipe (`←` LTR, `→` RTL): Non-destructive Triage tray (`Pin`, `Unread`, `Mute`,
 *   `Archive`).
 */
@Composable
fun WalkieSwipeChatRow(
    state: WalkieSwipeRowUiState,
    actions: WalkieSwipeRowActions,
    modifier: Modifier = Modifier,
    controller: WalkieSwipeRowController = remember(state.threadId) { WalkieSwipeRowController() },
    openRowId: String? = null,
    onOpenRowIdChange: (String?) -> Unit = {},
    reduceMotionOverride: Boolean? = null,
    cameraPreviewContent: (@Composable () -> Unit)? = null,
    rowContent: @Composable () -> Unit,
) {
    val palette = vipiPalette()
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val systemMotion = rememberVipiMotionEnabled()
    val reduceMotion = reduceMotionOverride ?: !systemMotion
    val view = LocalView.current
    val density = LocalDensity.current
    val exclusions = LocalSwipeExclusionRegistry.current
    val swipeConfig =
        remember(state, isRtl, reduceMotion) { state.toSwipeConfig(isRtl, reduceMotion) }

    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }

    LaunchedEffect(openRowId, state.selectionMode) {
        if (state.selectionMode || openRowId != state.threadId) {
            if (!controller.isDragging && controller.settledLogicalOffsetDp != 0) {
                controller.closeSettledTray()
            }
        }
    }

    val activeCapture = controller.activeCaptureFor(state.threadId)
    val latestSwipeConfig by rememberUpdatedState(swipeConfig)
    val latestActions by rememberUpdatedState(actions)
    LaunchedEffect(controller.gestureState.phase, activeCapture?.captureId, activeCapture?.mode) {
        if (!shouldRunWalkieTimer(activeCapture != null, controller.gestureState.phase)) {
            return@LaunchedEffect
        }
        while (controller.activeCaptureFor(state.threadId) != null) {
            val autoOutcome = controller.onTimerTick(latestSwipeConfig, System.currentTimeMillis())
            if (autoOutcome?.committedCapture != null) {
                VipiHaptics.sendCommit(view)
                latestActions.onExpressCommitted(autoOutcome.committedCapture!!)
                break
            }
            delay(50L)
        }
    }

    val currentLogicalDp = if (state.selectionMode) 0 else controller.currentLogicalOffsetDp()
    val targetLogicalOffsetPx = with(density) { currentLogicalDp.dp.toPx() }
    val animatedLogicalPxState =
        animateFloatAsState(
            targetValue = targetLogicalOffsetPx,
            animationSpec =
                when {
                    controller.isDragging -> snap()
                    reduceMotion ->
                        tween(WalkieFlowPolicy.MOTION_REDUCED_FADE_MS, easing = LinearEasing)
                    else -> VipiMotion.Snappy
                },
            label = "floor0-walkie-row-offset",
        )
    val currentTargetPx by rememberUpdatedState(targetLogicalOffsetPx)
    val currentSettledDp by rememberUpdatedState(controller.settledLogicalOffsetDp)
    val showLeadingBackdrop by remember {
        derivedStateOf {
            animatedLogicalPxState.value > 0.5f || currentTargetPx > 0.5f || currentSettledDp > 0
        }
    }
    val showTrailingBackdrop by remember {
        derivedStateOf {
            animatedLogicalPxState.value < -0.5f || currentTargetPx < -0.5f || currentSettledDp < 0
        }
    }

    val countdown =
        resolveDisplayedCountdown(
            rawCountdown = controller.activeCountdownFor(state.threadId),
            recordedElapsedMs = state.recordedElapsedMs,
        )
    val morphVisual =
        WalkieSwipeRowMath.computeMorphingVisualState(
            phase = controller.gestureState.phase,
            logicalOffsetDp = currentLogicalDp,
            activeMode = activeCapture?.mode,
            audioLevel = state.liveAudioLevel,
            elapsedMs = countdown?.elapsedMs ?: 0L,
            reduceMotion = reduceMotion,
            displayName = state.displayName,
            supportsCallMe = swipeConfig.effectiveSupportsCallMe,
        )
    val customA11yActions = rememberWalkieRowAccessibilityActions(swipeConfig, actions)

    Box(
        modifier =
            modifier.fillMaxWidth().zIndex(if (morphVisual.showMorphingVideoCircle) 20f else 0f)
    ) {
        Box(
            modifier =
                Modifier.fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .clipToBounds()
                    .testTag("walkie-swipe-row-${state.threadId}")
                    .onGloballyPositioned { coordinates = it }
                    .semantics { if (!state.selectionMode) customActions = customA11yActions }
                    .walkieRowPointerGesture(
                        threadId = state.threadId,
                        selectionMode = state.selectionMode,
                        swipeConfig = swipeConfig,
                        controller = controller,
                        actions = actions,
                        onOpenRowIdChange = onOpenRowIdChange,
                        exclusions = exclusions,
                        coordinatesProvider = { coordinates },
                    )
        ) {
            if (showLeadingBackdrop || showTrailingBackdrop) {
                WalkieRowSwipeBackdrop(
                    WalkieBackdropParams(
                        showLeading = showLeadingBackdrop,
                        swipeConfig = swipeConfig,
                        threadId = state.threadId,
                        phase = controller.gestureState.phase,
                        countdown = countdown,
                        audioLevel = state.liveAudioLevel,
                        captionsEnabled = state.captionsEnabled,
                        transcriptPreview = activeCapture?.liveTranscriptPreview.orEmpty(),
                        reduceMotion = reduceMotion,
                        palette = palette,
                        onCallMeTap = {
                            controller.closeSettledTray()
                            onOpenRowIdChange(null)
                            actions.onCallMeTap()
                        },
                        onTriageAction = { kind ->
                            controller.closeSettledTray()
                            onOpenRowIdChange(null)
                            actions.onTriageAction(kind)
                        },
                    )
                )
            }

            Box(
                modifier =
                    Modifier.fillMaxWidth()
                        .graphicsLayer {
                            val offset = animatedLogicalPxState.value
                            translationX = if (isRtl) -offset else offset
                        }
                        .drawBehind {
                            if (abs(animatedLogicalPxState.value) > 0.5f) {
                                drawRect(palette.surface)
                            }
                        }
                        .clickable(enabled = !controller.isDragging) {
                            if (controller.settledLogicalOffsetDp != 0) {
                                controller.closeSettledTray()
                                onOpenRowIdChange(null)
                            } else {
                                onOpenRowIdChange(null)
                                actions.onOpenThread()
                            }
                        }
            ) {
                rowContent()
                if (morphVisual.showWalkieAvatarPulse) {
                    WalkieAvatarAudioPulseHalo(
                        visualState = morphVisual,
                        palette = palette,
                        modifier = Modifier.align(Alignment.CenterStart),
                    )
                }
            }
        }

        WalkieRowVideoCircleSync(
            ownerKey = state.threadId,
            visualState = morphVisual,
            countdown = countdown,
            palette = palette,
            swipePhase = controller.gestureState.phase,
            cameraPreviewContent = cameraPreviewContent,
        )
    }
}

private data class WalkieBackdropParams(
    val showLeading: Boolean,
    val swipeConfig: ChatRowSwipeConfig,
    val threadId: String,
    val phase: ChatRowSwipePhase,
    val countdown: ExpressCaptureCountdown?,
    val audioLevel: Float,
    val captionsEnabled: Boolean,
    val transcriptPreview: String,
    val reduceMotion: Boolean,
    val palette: co.fallsoft.vipi.ui.VipiPalette,
    val onCallMeTap: () -> Unit,
    val onTriageAction: (co.fallsoft.vipi.walkieflow.TriageActionKind) -> Unit,
)

@Composable
private fun BoxScope.WalkieRowSwipeBackdrop(params: WalkieBackdropParams) {
    if (params.showLeading) {
        val showCallMeTray =
            params.swipeConfig.effectiveSupportsCallMe &&
                (params.phase == ChatRowSwipePhase.CALL_ME_PEEK ||
                    params.phase == ChatRowSwipePhase.CALL_ME_ARMED)
        if (showCallMeTray) {
            CallMeLeadingTrayButton(
                threadId = params.threadId,
                armed = params.phase == ChatRowSwipePhase.CALL_ME_ARMED,
                palette = params.palette,
                onTap = params.onCallMeTap,
                modifier = Modifier.align(Alignment.CenterStart).fillMaxHeight(),
            )
        } else {
            ExpressLeadingBackdrop(
                phase = params.phase,
                countdown = params.countdown,
                audioLevel = params.audioLevel,
                captionsEnabled = params.captionsEnabled,
                transcriptPreview = params.transcriptPreview,
                reduceMotion = params.reduceMotion,
                palette = params.palette,
                modifier = Modifier.align(Alignment.CenterStart).fillMaxSize(),
            )
        }
    } else {
        TriageTrailingTray(
            threadId = params.threadId,
            swipeConfig = params.swipeConfig,
            palette = params.palette,
            onSelectAction = params.onTriageAction,
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
        )
    }
}

@Composable
private fun WalkieRowVideoCircleSync(
    ownerKey: String,
    visualState: WalkieMorphingCircleVisualState,
    countdown: ExpressCaptureCountdown?,
    palette: co.fallsoft.vipi.ui.VipiPalette,
    swipePhase: ChatRowSwipePhase,
    cameraPreviewContent: (@Composable () -> Unit)?,
) {
    val overlayHost = LocalVideoCircleOverlayHost.current
    val shouldShowCircle = visualState.showMorphingVideoCircle && countdown != null
    if (overlayHost != null) {
        SideEffect {
            if (shouldShowCircle && countdown != null) {
                overlayHost.publish(
                    VideoCircleOverlayPayload(
                        ownerKey = ownerKey,
                        visualState = visualState,
                        countdown = countdown,
                        swipePhase = swipePhase,
                        cameraPreviewContent = cameraPreviewContent,
                    )
                )
            } else {
                overlayHost.clearIfOwner(ownerKey)
            }
        }
        DisposableEffect(overlayHost, ownerKey) {
            onDispose { overlayHost.clearIfOwner(ownerKey) }
        }
    } else if (shouldShowCircle && countdown != null) {
        Box(Modifier.fillMaxWidth()) {
            WalkieMorphingVideoCircleOverlay(
                visualState = visualState,
                countdown = countdown,
                palette = palette,
                swipePhase = swipePhase,
                cameraPreviewContent = cameraPreviewContent,
            )
        }
    }
}

private fun shouldRunWalkieTimer(hasActiveCapture: Boolean, phase: ChatRowSwipePhase): Boolean =
    hasActiveCapture ||
        phase == ChatRowSwipePhase.EXPRESS_WALKIE_PTT ||
        phase == ChatRowSwipePhase.EXPRESS_VIDEO_CIRCLE

private fun resolveDisplayedCountdown(
    rawCountdown: ExpressCaptureCountdown?,
    recordedElapsedMs: Long?,
): ExpressCaptureCountdown? {
    if (rawCountdown == null || recordedElapsedMs == null) return rawCountdown
    if (recordedElapsedMs <= rawCountdown.elapsedMs) return rawCountdown
    val clampedElapsed = recordedElapsedMs.coerceIn(0L, rawCountdown.maxDurationMs)
    val remaining = (rawCountdown.maxDurationMs - clampedElapsed).coerceAtLeast(0L)
    return rawCountdown.copy(
        elapsedMs = clampedElapsed,
        remainingMs = remaining,
        remainingSecondsCeil = ((remaining + 999L) / 1_000L).toInt(),
        progressFraction =
            (clampedElapsed.toFloat() / rawCountdown.maxDurationMs.toFloat()).coerceIn(0f, 1f),
        formattedElapsed = WalkieSwipeRowMath.formatDurationClock(clampedElapsed),
    )
}

private fun emitRowHaptic(view: android.view.View, cue: WalkieRowHapticCue?) {
    when (cue) {
        WalkieRowHapticCue.CALL_ME_ARM -> VipiHaptics.swipeThresholdArm(view)
        WalkieRowHapticCue.WALKIE_START -> VipiHaptics.voiceRecordStart(view)
        WalkieRowHapticCue.VIDEO_CIRCLE_LOCK -> VipiHaptics.voiceLockSnap(view)
        WalkieRowHapticCue.CANCEL_ZONE_WARN -> VipiHaptics.voiceDiscard(view)
        WalkieRowHapticCue.TRIAGE_ARM -> VipiHaptics.swipeThresholdArm(view)
        WalkieRowHapticCue.CAPTURE_COMMIT -> VipiHaptics.sendCommit(view)
        null -> Unit
    }
}

private data class WalkiePointerLoopContext(
    val threadId: String,
    val view: android.view.View,
    val density: androidx.compose.ui.unit.Density,
    val controller: WalkieSwipeRowController,
    val latestConfig: () -> ChatRowSwipeConfig,
    val latestActions: () -> WalkieSwipeRowActions,
    val latestOnOpenRow: () -> (String?) -> Unit,
)

private suspend fun androidx.compose.ui.input.pointer.AwaitPointerEventScope
    .trackWalkieRowPointerLoop(
    down: androidx.compose.ui.input.pointer.PointerInputChange,
    ctx: WalkiePointerLoopContext,
) {
    var finishedCleanly = false
    try {
        while (true) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
            val cfg = ctx.latestConfig()
            val rawDxDp =
                with(ctx.density) {
                    (change.position.x - down.position.x).toDp().value.roundToInt()
                }
            val rawDyDp =
                with(ctx.density) {
                    (change.position.y - down.position.y).toDp().value.roundToInt()
                }
            val nowMs = System.currentTimeMillis()
            if (!change.pressed) {
                val lock = ctx.controller.gestureState.directionLock
                if (lock == SwipeDirectionLock.EXPRESS || lock == SwipeDirectionLock.TRIAGE) {
                    change.consume()
                }
                val outcome = ctx.controller.onDragEnded(cfg, nowMs)
                dispatchReleaseOutcome(
                    threadId = ctx.threadId,
                    outcome = outcome,
                    view = ctx.view,
                    reduceMotion = cfg.reduceMotion,
                    actions = ctx.latestActions(),
                    onOpenRowIdChange = ctx.latestOnOpenRow(),
                )
                finishedCleanly = true
                break
            }
            val cue = ctx.controller.onDragDelta(cfg, rawDxDp, rawDyDp, nowMs)
            emitRowHaptic(ctx.view, cue)
            val lock = ctx.controller.gestureState.directionLock
            if (
                lock == SwipeDirectionLock.SYSTEM_EDGE_REJECTED ||
                    lock == SwipeDirectionLock.VERTICAL_REJECTED
            ) {
                ctx.controller.onDragCancelled(ctx.threadId)
                finishedCleanly = true
                break
            }
            if (lock == SwipeDirectionLock.EXPRESS || lock == SwipeDirectionLock.TRIAGE) {
                ctx.latestOnOpenRow()(ctx.threadId)
                change.consume()
            }
        }
    } finally {
        if (!finishedCleanly) {
            ctx.controller.onDragCancelled(ctx.threadId)
        }
    }
}

private fun Modifier.walkieRowPointerGesture(
    threadId: String,
    selectionMode: Boolean,
    swipeConfig: ChatRowSwipeConfig,
    controller: WalkieSwipeRowController,
    actions: WalkieSwipeRowActions,
    onOpenRowIdChange: (String?) -> Unit,
    exclusions: SwipeExclusionRegistry?,
    coordinatesProvider: () -> LayoutCoordinates?,
): Modifier = composed {
    val view = LocalView.current
    val density = LocalDensity.current
    val latestConfig by rememberUpdatedState(swipeConfig)
    val latestActions by rememberUpdatedState(actions)
    val latestOnOpenRow by rememberUpdatedState(onOpenRowIdChange)

    pointerInput(threadId, selectionMode, swipeConfig.isRtl, exclusions) {
        if (selectionMode) return@pointerInput
        val loopCtx =
            WalkiePointerLoopContext(
                threadId = threadId,
                view = view,
                density = density,
                controller = controller,
                latestConfig = { latestConfig },
                latestActions = { latestActions },
                latestOnOpenRow = { latestOnOpenRow },
            )
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val coords = coordinatesProvider()?.takeIf { it.isAttached } ?: return@awaitEachGesture
            val windowPos = coords.localToWindow(down.position)
            if (exclusions?.contains(windowPos) == true) return@awaitEachGesture

            val rowWidthDp = with(density) { coords.size.width.toDp().value.roundToInt() }
            val startXDp = with(density) { down.position.x.toDp().value.roundToInt() }
            // Never intercept taps landing inside an open settled tray ("Call me" or Triage).
            val settled = controller.settledLogicalOffsetDp
            if (settled > 0) {
                val insideLeadingTray =
                    if (latestConfig.isRtl) (rowWidthDp - startXDp) < settled
                    else startXDp < settled
                if (insideLeadingTray) return@awaitEachGesture
            } else if (settled < 0) {
                val trayW = -settled
                val insideTrailingTray =
                    if (latestConfig.isRtl) startXDp < trayW else (rowWidthDp - startXDp) < trayW
                if (insideTrailingTray) return@awaitEachGesture
            }
            val started =
                controller.onDragBegan(
                    config = latestConfig,
                    startXInRowDp = startXDp,
                    rowWidthDp = rowWidthDp,
                    nowMs = System.currentTimeMillis(),
                    selectionMode = selectionMode,
                )
            if (started) {
                trackWalkieRowPointerLoop(down, loopCtx)
            }
        }
    }
}

private fun dispatchReleaseOutcome(
    threadId: String,
    outcome: ChatRowReleaseOutcome,
    view: android.view.View,
    reduceMotion: Boolean,
    actions: WalkieSwipeRowActions,
    onOpenRowIdChange: (String?) -> Unit,
) {
    when (outcome.kind) {
        ChatRowReleaseKind.COMMITTED_WALKIE_PTT,
        ChatRowReleaseKind.COMMITTED_VIDEO_CIRCLE -> {
            if (!reduceMotion) VipiHaptics.sendCommit(view)
            onOpenRowIdChange(null)
            outcome.committedCapture?.let(actions.onExpressCommitted)
        }
        ChatRowReleaseKind.CANCELLED_IN_CANCEL_ZONE -> {
            onOpenRowIdChange(null)
            actions.onExpressCancelled()
        }
        ChatRowReleaseKind.SETTLED_CALL_ME_OPEN,
        ChatRowReleaseKind.SETTLED_TRIAGE_OPEN -> onOpenRowIdChange(threadId)
        ChatRowReleaseKind.DISCARDED_TOO_SHORT,
        ChatRowReleaseKind.DISMISSED_NOOP -> {
            onOpenRowIdChange(null)
            actions.onExpressCancelled()
        }
    }
}

@Composable
private fun CallMeLeadingTrayButton(
    threadId: String,
    armed: Boolean,
    palette: VipiPalette,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bgColor = if (armed) palette.action else palette.action.copy(alpha = 0.72f)
    val fgColor = palette.onAction
    Box(
        modifier =
            modifier
                .width(WalkieFlowPolicy.CALL_ME_TRAY_WIDTH_DP.dp)
                .background(bgColor)
                .testTag("inbox-swipe-call-me-$threadId")
                .clickable(onClick = onTap),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.layout.Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.padding(horizontal = 6.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.PhoneCallback,
                contentDescription = null,
                tint = fgColor,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = stringResource(R.string.floor0_swipe_call_me),
                color = fgColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ExpressLeadingBackdrop(
    phase: ChatRowSwipePhase,
    countdown: ExpressCaptureCountdown?,
    audioLevel: Float,
    captionsEnabled: Boolean,
    transcriptPreview: String,
    reduceMotion: Boolean,
    palette: VipiPalette,
    modifier: Modifier = Modifier,
) {
    val isCancel = phase == ChatRowSwipePhase.EXPRESS_CANCEL_ZONE
    val isVideo = phase == ChatRowSwipePhase.EXPRESS_VIDEO_CIRCLE
    val containerColor =
        when {
            isCancel -> palette.failed.copy(alpha = 0.16f)
            isVideo -> palette.spokenFill
            phase == ChatRowSwipePhase.EXPRESS_WALKIE_PTT -> palette.outgoing
            else -> palette.subdued
        }
    val contentColor =
        when {
            isCancel -> vipiDestructiveTextColor(palette)
            isVideo -> palette.spokenInk
            phase == ChatRowSwipePhase.EXPRESS_WALKIE_PTT -> palette.outgoingInk
            else -> palette.ink
        }

    Row(
        modifier =
            modifier.background(containerColor).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector =
                when {
                    isCancel -> Icons.Outlined.Close
                    isVideo -> Icons.Outlined.Videocam
                    else -> Icons.Outlined.Mic
                },
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(20.dp),
        )

        if (isCancel) {
            Text(
                text = stringResource(R.string.floor0_express_cancel_hint),
                color = contentColor,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        } else if (phase == ChatRowSwipePhase.EXPRESS_WALKIE_PTT && countdown != null) {
            WalkieInlineWaveformStrip(
                elapsedMs = countdown.elapsedMs,
                audioLevel = audioLevel,
                reduceMotion = reduceMotion,
                barColor = palette.action,
            )
            if (captionsEnabled && transcriptPreview.isNotBlank()) {
                Text(
                    text = transcriptPreview,
                    color = contentColor.copy(alpha = 0.85f),
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
        }

        if (countdown != null && !isCancel) {
            Text(
                text = countdown.formattedElapsed,
                color = contentColor,
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun WalkieInlineWaveformStrip(
    elapsedMs: Long,
    audioLevel: Float,
    reduceMotion: Boolean,
    barColor: Color,
) {
    val bars =
        remember(elapsedMs / 80L, audioLevel, reduceMotion) {
            WalkieSwipeRowMath.computeWaveformBars(elapsedMs, audioLevel, reduceMotion)
        }
    Canvas(modifier = Modifier.width(56.dp).height(22.dp)) {
        val count = bars.size
        val step = size.width / count.toFloat()
        val strokeW = (step * 0.54f).coerceAtLeast(2.dp.toPx())
        bars.forEachIndexed { idx, amp ->
            val h = (size.height * amp).coerceAtLeast(3.dp.toPx())
            val x = idx * step + step * 0.5f
            val yTop = (size.height - h) * 0.5f
            drawLine(
                color = barColor,
                start = Offset(x, yTop),
                end = Offset(x, yTop + h),
                strokeWidth = strokeW,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun rememberWalkieRowAccessibilityActions(
    config: ChatRowSwipeConfig,
    actions: WalkieSwipeRowActions,
): List<CustomAccessibilityAction> {
    val callMeLabel = stringResource(R.string.floor0_swipe_call_me)
    val walkieLabel = stringResource(R.string.floor0_walkie_a11y_action)
    val videoLabel = stringResource(R.string.floor0_video_circle_a11y_action)
    val pinLabel =
        stringResource(
            if (config.isPinned) R.string.inbox_action_unpin else R.string.inbox_action_pin
        )
    val unreadLabel =
        stringResource(
            if (config.isUnread) R.string.inbox_action_mark_read
            else R.string.inbox_action_mark_unread
        )
    val muteLabel =
        stringResource(
            if (config.isMuted) R.string.call_action_unmute else R.string.call_action_mute
        )
    val archiveLabel =
        stringResource(
            if (config.isArchived) R.string.inbox_action_unarchive
            else R.string.inbox_action_archive
        )

    return remember(
        config.effectiveSupportsCallMe,
        config.isTrusted,
        config.isGuest,
        callMeLabel,
        walkieLabel,
        videoLabel,
        pinLabel,
        unreadLabel,
        muteLabel,
        archiveLabel,
        actions,
    ) {
        buildList {
            if (config.effectiveSupportsCallMe) {
                add(
                    CustomAccessibilityAction(callMeLabel) {
                        actions.onCallMeTap()
                        true
                    }
                )
            }
            if (config.isTrusted && !config.isGuest) {
                add(
                    CustomAccessibilityAction(walkieLabel) {
                        actions.onQuickWalkieAction()
                        true
                    }
                )
                add(
                    CustomAccessibilityAction(videoLabel) {
                        actions.onQuickVideoCircleAction()
                        true
                    }
                )
            }
            if (!config.isGuest) {
                add(
                    CustomAccessibilityAction(pinLabel) {
                        actions.onTriageAction(TriageActionKind.PIN)
                        true
                    }
                )
            }
            add(
                CustomAccessibilityAction(unreadLabel) {
                    actions.onTriageAction(TriageActionKind.UNREAD)
                    true
                }
            )
            add(
                CustomAccessibilityAction(muteLabel) {
                    actions.onTriageAction(TriageActionKind.MUTE)
                    true
                }
            )
            if (!config.isGuest) {
                add(
                    CustomAccessibilityAction(archiveLabel) {
                        actions.onTriageAction(TriageActionKind.ARCHIVE)
                        true
                    }
                )
            }
        }
    }
}
