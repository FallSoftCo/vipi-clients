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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.MarkChatRead
import androidx.compose.material.icons.outlined.MarkChatUnread
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import co.fallsoft.vipi.walkieflow.ChatRowSwipeEngine
import co.fallsoft.vipi.walkieflow.ChatRowSwipePhase
import co.fallsoft.vipi.walkieflow.SwipeDirectionLock
import co.fallsoft.vipi.walkieflow.TriageActionKind
import co.fallsoft.vipi.walkieflow.VideoCircleCropSpec
import co.fallsoft.vipi.walkieflow.WalkieFlowPolicy
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/**
 * Floor `0` Chat List row wrapper providing split horizontal swipe physics:
 * - Leading swipe (`→` LTR, `←` RTL): Inline Walkie-Talkie PTT audio bar (`>= 48dp`) escalating on
 *   deep pull (`>= 132dp`) into an instant `<= 15s` `1:1` Circular Video Circle viewfinder, with
 *   hysteresis slide-back cancel (`< 32dp` / `< 88dp`) and strict 20dp system back-edge protection.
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
        if (state.selectionMode || (openRowId != null && openRowId != state.threadId)) {
            if (!controller.isDragging && controller.settledLogicalOffsetDp != 0) {
                controller.closeSettledTray()
            }
        }
    }

    val activeCapture = controller.activeCaptureFor(state.threadId)
    LaunchedEffect(activeCapture?.captureId, activeCapture?.mode) {
        if (activeCapture == null) return@LaunchedEffect
        while (controller.activeCaptureFor(state.threadId) != null) {
            delay(50L)
            val autoOutcome = controller.onTimerTick(swipeConfig, System.currentTimeMillis())
            if (autoOutcome?.committedCapture != null) {
                VipiHaptics.sendCommit(view)
                actions.onExpressCommitted(autoOutcome.committedCapture!!)
                break
            }
        }
    }

    val targetLogicalOffsetPx = with(density) { controller.currentLogicalOffsetDp().dp.toPx() }
    val animatedLogicalPx by
        animateFloatAsState(
            targetValue = if (state.selectionMode) 0f else targetLogicalOffsetPx,
            animationSpec =
                when {
                    controller.isDragging -> snap()
                    reduceMotion ->
                        tween(WalkieFlowPolicy.MOTION_REDUCED_FADE_MS, easing = LinearEasing)
                    else -> VipiMotion.Snappy
                },
            label = "floor0-walkie-row-offset",
        )

    val countdown = controller.activeCountdownFor(state.threadId)
    val customA11yActions = rememberWalkieRowAccessibilityActions(swipeConfig, actions)

    Column(modifier = modifier.fillMaxWidth()) {
        if (
            controller.gestureState.phase == ChatRowSwipePhase.EXPRESS_VIDEO_CIRCLE &&
                countdown != null
        ) {
            VideoCircleViewfinderBanner(
                displayName = state.displayName,
                countdown = countdown,
                transcriptPreview = activeCapture?.liveTranscriptPreview.orEmpty(),
                captionsEnabled = state.captionsEnabled,
                palette = palette,
                cameraPreviewContent = cameraPreviewContent,
            )
        }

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
            if (animatedLogicalPx > 0.5f) {
                ExpressLeadingBackdrop(
                    phase = controller.gestureState.phase,
                    countdown = countdown,
                    audioLevel = state.liveAudioLevel,
                    captionsEnabled = state.captionsEnabled,
                    transcriptPreview = activeCapture?.liveTranscriptPreview.orEmpty(),
                    reduceMotion = reduceMotion,
                    palette = palette,
                    modifier = Modifier.align(Alignment.CenterStart).fillMaxSize(),
                )
            } else if (animatedLogicalPx < -0.5f) {
                TriageTrailingTray(
                    threadId = state.threadId,
                    swipeConfig = swipeConfig,
                    palette = palette,
                    onSelectAction = { kind ->
                        controller.closeSettledTray()
                        onOpenRowIdChange(null)
                        actions.onTriageAction(kind)
                    },
                    modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                )
            }

            Box(
                modifier =
                    Modifier.fillMaxWidth()
                        .graphicsLayer {
                            translationX = if (isRtl) -animatedLogicalPx else animatedLogicalPx
                        }
                        .background(
                            if (kotlin.math.abs(animatedLogicalPx) > 0.5f) palette.surface
                            else Color.Transparent
                        )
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
            }
        }
    }
}

private fun emitRowHaptic(view: android.view.View, cue: WalkieRowHapticCue?) {
    when (cue) {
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
        ChatRowReleaseKind.SETTLED_TRIAGE_OPEN -> onOpenRowIdChange(threadId)
        ChatRowReleaseKind.DISCARDED_TOO_SHORT,
        ChatRowReleaseKind.DISMISSED_NOOP -> onOpenRowIdChange(null)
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
            modifier.background(containerColor).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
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

/**
 * Crisp `1:1` Circular Video Circle (`<= 15s`) viewfinder ring rendered above the active row during
 * deep leading pull (`>= 132dp`).
 */
@Composable
internal fun VideoCircleViewfinderBanner(
    displayName: String,
    countdown: ExpressCaptureCountdown,
    transcriptPreview: String,
    captionsEnabled: Boolean,
    palette: VipiPalette,
    modifier: Modifier = Modifier,
    cropSpec: VideoCircleCropSpec = VideoCircleCropSpec(),
    cameraPreviewContent: (@Composable () -> Unit)? = null,
) {
    val ringDiameter = 128.dp
    val viewfinderA11y =
        stringResource(
            R.string.floor0_video_circle_viewfinder_a11y,
            countdown.remainingSecondsCeil,
        )

    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp)
                .testTag("video-circle-viewfinder")
                .semantics { contentDescription = viewfinderA11y },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(ringDiameter),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.size(ringDiameter - 10.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors =
                                    listOf(
                                        palette.outgoing.copy(alpha = 0.78f),
                                        palette.spokenFill,
                                    )
                            )
                        ),
            ) {
                if (cameraPreviewContent != null) {
                    cameraPreviewContent()
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Videocam,
                        contentDescription = null,
                        tint = palette.spokenInk,
                        modifier = Modifier.size(32.dp),
                    )
                }
            }

            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokePx = 3.dp.toPx()
                val inset = strokePx * 0.5f
                val arcSize = Size(size.width - strokePx, size.height - strokePx)
                drawArc(
                    color = palette.separator,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
                drawArc(
                    color = palette.action,
                    startAngle = -90f,
                    sweepAngle = 360f * countdown.progressFraction,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = displayName,
                color = palette.ink,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = countdown.formattedElapsed,
                color = palette.action,
                fontFamily = FontFamily.Monospace,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (captionsEnabled && transcriptPreview.isNotBlank()) {
                Text(
                    text = transcriptPreview,
                    color = palette.secondary,
                    fontSize = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun TriageTrailingTray(
    threadId: String,
    swipeConfig: ChatRowSwipeConfig,
    palette: VipiPalette,
    onSelectAction: (TriageActionKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    val actions =
        remember(swipeConfig.isGuest) {
            ChatRowSwipeEngine.triageActionsForRow(swipeConfig.isGuest)
        }
    val totalTrayDp =
        if (swipeConfig.isGuest) WalkieFlowPolicy.TRIAGE_GUEST_TRAY_WIDTH_DP
        else WalkieFlowPolicy.TRIAGE_TRAY_WIDTH_DP
    val tileWidthDp = (totalTrayDp.toFloat() / actions.size.coerceAtLeast(1)).dp

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        actions.forEach { kind ->
            val (label, icon, bg, fg) = resolveTriageTileVisuals(kind, swipeConfig, palette)
            TriageTileButton(
                label = label,
                icon = icon,
                container = bg,
                content = fg,
                width = tileWidthDp,
                tag = "walkie-triage-${kind.wire}-$threadId",
                onClick = { onSelectAction(kind) },
            )
        }
    }
}

private data class TriageTileVisual(
    val label: String,
    val icon: ImageVector,
    val container: Color,
    val content: Color,
)

@Composable
private fun resolveTriageTileVisuals(
    kind: TriageActionKind,
    config: ChatRowSwipeConfig,
    palette: VipiPalette,
): TriageTileVisual =
    when (kind) {
        TriageActionKind.PIN ->
            TriageTileVisual(
                label =
                    stringResource(
                        if (config.isPinned) R.string.inbox_action_unpin
                        else R.string.inbox_action_pin
                    ),
                icon = Icons.Outlined.PushPin,
                container = palette.action,
                content = palette.onAction,
            )
        TriageActionKind.UNREAD ->
            TriageTileVisual(
                label =
                    stringResource(
                        if (config.isUnread) R.string.inbox_action_read_short
                        else R.string.inbox_action_unread_short
                    ),
                icon =
                    if (config.isUnread) Icons.Outlined.MarkChatRead
                    else Icons.Outlined.MarkChatUnread,
                container = palette.practiceFill,
                content = palette.practiceInk,
            )
        TriageActionKind.MUTE ->
            TriageTileVisual(
                label =
                    stringResource(
                        if (config.isMuted) R.string.call_action_unmute
                        else R.string.call_action_mute
                    ),
                icon =
                    if (config.isMuted) Icons.Outlined.NotificationsActive
                    else Icons.Outlined.NotificationsOff,
                container = palette.subdued,
                content = palette.ink,
            )
        TriageActionKind.ARCHIVE ->
            TriageTileVisual(
                label =
                    stringResource(
                        if (config.isArchived) R.string.inbox_action_unarchive
                        else R.string.inbox_action_archive
                    ),
                icon = if (config.isArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                container = palette.focus,
                content = palette.onAction,
            )
    }

@Composable
private fun TriageTileButton(
    label: String,
    icon: ImageVector,
    container: Color,
    content: Color,
    width: Dp,
    tag: String,
    onClick: () -> Unit,
) {
    Column(
        modifier =
            Modifier.width(width)
                .fillMaxHeight()
                .background(container)
                .testTag(tag)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 2.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = content,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun rememberWalkieRowAccessibilityActions(
    config: ChatRowSwipeConfig,
    actions: WalkieSwipeRowActions,
): List<CustomAccessibilityAction> {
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
        config,
        walkieLabel,
        videoLabel,
        pinLabel,
        unreadLabel,
        muteLabel,
        archiveLabel,
    ) {
        ChatRowSwipeEngine.accessibilityActions(config).map { desc ->
            when (desc.id) {
                "walkie_talkie" ->
                    CustomAccessibilityAction(walkieLabel) {
                        actions.onQuickWalkieAction()
                        true
                    }
                "video_circle" ->
                    CustomAccessibilityAction(videoLabel) {
                        actions.onQuickVideoCircleAction()
                        true
                    }
                "pin" ->
                    CustomAccessibilityAction(pinLabel) {
                        actions.onTriageAction(TriageActionKind.PIN)
                        true
                    }
                "mute" ->
                    CustomAccessibilityAction(muteLabel) {
                        actions.onTriageAction(TriageActionKind.MUTE)
                        true
                    }
                "archive" ->
                    CustomAccessibilityAction(archiveLabel) {
                        actions.onTriageAction(TriageActionKind.ARCHIVE)
                        true
                    }
                else ->
                    CustomAccessibilityAction(unreadLabel) {
                        actions.onTriageAction(TriageActionKind.UNREAD)
                        true
                    }
            }
        }
    }
}
