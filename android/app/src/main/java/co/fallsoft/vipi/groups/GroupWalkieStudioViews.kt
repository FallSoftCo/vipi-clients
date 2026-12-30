package co.fallsoft.vipi.groups

import android.os.SystemClock
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.chat.WalkieAudioPipeline
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiPalette
import java.util.Locale
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

internal fun handleWalkieBannerPressUp(
    pipeline: WalkieAudioPipeline,
    startedHandsFree: Boolean,
    releasedNormally: Boolean,
    holdDurationMs: Long,
    view: android.view.View,
    onEnterHandsFree: () -> Unit,
    onResetHandsFree: () -> Unit,
    onCommit: () -> Unit,
) {
    if (!pipeline.isRecording) return
    if (startedHandsFree) {
        if (releasedNormally) onCommit()
        return
    }
    if (!releasedNormally) {
        onResetHandsFree()
        pipeline.cancel()
        VipiHaptics.voiceDiscard(view)
        return
    }
    if (
        GroupWalkieInlinePolicy.shouldToggleHandsFreeOnRelease(
            startedHandsFree = false,
            releasedNormally = true,
            holdDurationMs = holdDurationMs,
        )
    ) {
        onEnterHandsFree()
        VipiHaptics.voiceLockSnap(view)
    } else {
        onCommit()
    }
}

internal fun normalizeWalkieUnit(value: Float): Float =
    if (value.isFinite()) value.coerceIn(0f, 1f) else 0f

internal fun formatWalkieBannerTimer(elapsedMs: Long): String {
    val totalSeconds = elapsedMs.coerceAtLeast(0L) / 1_000L
    return String.format(Locale.ROOT, "%d:%02d", totalSeconds / 60L, totalSeconds % 60L)
}

internal fun resolveWalkieSpeakerIndicator(
    isRecording: Boolean,
    isEncrypting: Boolean,
    activeSpeakerName: String? = null,
    elapsedMs: Long = 0L,
): String {
    val speaker = activeSpeakerName?.trim()?.takeIf { it.isNotEmpty() }
    return when {
        isEncrypting -> "Sending…"
        isRecording -> "Live · ${formatWalkieBannerTimer(elapsedMs)}"
        speaker != null -> "$speaker is talking"
        else -> "Tap or hold anywhere"
    }
}

internal fun appendWalkieAmplitudeHistory(
    history: List<Float>,
    nextAmplitude: Float,
    barCount: Int = GroupWalkieInlinePolicy.WAVEFORM_BAR_COUNT,
): List<Float> {
    val count = barCount.coerceAtLeast(1)
    val normalized = normalizeWalkieUnit(nextAmplitude)
    if (count == 1) return listOf(normalized)
    val retained = history.takeLast(count - 1)
    val pad = (count - 1) - retained.size
    return buildList(count) {
        repeat(pad) { add(0f) }
        retained.forEach { add(normalizeWalkieUnit(it)) }
        add(normalized)
    }
}

internal fun resolveWalkieBannerWaveformBars(
    history: List<Float>,
    isRecording: Boolean,
    isEncrypting: Boolean,
    isIncomingPlaying: Boolean,
    phaseRad: Float,
    barCount: Int = GroupWalkieInlinePolicy.WAVEFORM_BAR_COUNT,
): List<Float> {
    val count = barCount.coerceAtLeast(1)
    val safePhase = if (phaseRad.isFinite()) phaseRad else 0f
    val denom = (count - 1).coerceAtLeast(1).toFloat()
    val head =
        ((count - 1) * GroupWalkieInlinePolicy.PLAYHEAD_FRACTION).toInt().coerceIn(0, count - 1)
    val recordedSlots = head + 1
    val tail = if (isRecording) history.takeLast(recordedSlots) else emptyList()
    val pad = recordedSlots - tail.size
    return List(count) { index ->
        val t = index / denom
        val env = sin(t * PI).toFloat()
        when {
            isRecording -> resolveRecordingBar(index, head, pad, tail)
            isEncrypting -> resolveEncryptingBar(t, safePhase)
            isIncomingPlaying -> resolveIncomingBar(t, env, safePhase)
            else -> resolveIdleBar(t, env, safePhase)
        }
    }
}

private fun resolveRecordingBar(index: Int, head: Int, pad: Int, tail: List<Float>): Float {
    if (index > head) return 0f
    val sample = if (index < pad) 0f else normalizeWalkieUnit(tail[index - pad])
    // Preserve crisp dynamic contrast: silence stays a whisper tick, syllables bloom sharply.
    val shaped = sample.pow(0.72f)
    val harmonic = 0.88f + 0.12f * sin(index * 1.73f)
    return (0.055f + shaped * 0.92f * harmonic).coerceIn(0.05f, 1.0f)
}

private fun resolveEncryptingBar(t: Float, safePhase: Float): Float {
    val pulse = (sin(safePhase * 1.8f - t * 6.8f) + 1f) * 0.5f
    return (0.06f + pulse.pow(1.4f) * 0.34f).coerceIn(0.05f, 0.44f)
}

private fun resolveIncomingBar(t: Float, env: Float, safePhase: Float): Float {
    val contour =
        (0.42f +
                0.34f * sin(safePhase * 1.2f + t * 11.4f) +
                0.24f * sin(safePhase * 0.8f - t * 19.7f))
            .coerceIn(0f, 1f)
    val micro = 0.82f + 0.18f * sin(t * 47f)
    return (0.07f + contour * 0.72f * (0.35f + 0.65f * env) * micro).coerceIn(0.06f, 0.84f)
}

private fun resolveIdleBar(t: Float, env: Float, safePhase: Float): Float {
    val breeze = (sin(safePhase * 0.55f + t * 5.6f) + 1f) * 0.5f
    val micro = 0.75f + 0.25f * ((sin(t * 62f + safePhase * 0.4f) + 1f) * 0.5f)
    return (0.05f + breeze * 0.14f * (0.28f + 0.72f * env) * micro).coerceIn(0.045f, 0.22f)
}

@Composable
internal fun rememberWalkieRevealHeightDp(
    controller: GroupWalkieInlineController?,
    showExpandedStage: Boolean,
    expanded: Boolean,
    isRecording: Boolean,
    isEncrypting: Boolean,
    isIncomingPlaying: Boolean,
    motionEnabled: Boolean,
    onRevealHeightChanged: (Dp) -> Unit,
): Pair<Dp, Boolean> {
    val density = LocalDensity.current
    val activePullTravelPx =
        if (controller != null && controller.isFingerDown && controller.pullUpEngagedAtBottom) {
            controller.pullUpTravelPx
        } else {
            0f
        }
    val pullTravelDp = with(density) { activePullTravelPx.toDp().value }
    val targetRevealDp =
        GroupWalkieInlinePolicy.resolveRevealHeightDp(
                expanded = expanded,
                isRecording = isRecording,
                isEncrypting = isEncrypting,
                isIncomingPlaying = isIncomingPlaying,
                pullUpTravelDp = pullTravelDp,
            )
            .dp
    val isLivePeeling = !showExpandedStage && activePullTravelPx > 0f
    val revealHeightDp by
        animateDpAsState(
            targetValue = targetRevealDp,
            animationSpec =
                if (!motionEnabled || isLivePeeling) snap()
                else spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMedium),
            label = "group-walkie-reveal-height",
        )
    LaunchedEffect(revealHeightDp) { onRevealHeightChanged(revealHeightDp) }
    DisposableEffect(Unit) { onDispose { onRevealHeightChanged(0.dp) } }
    return revealHeightDp to isLivePeeling
}

internal fun Modifier.recessedInnerShadow(
    topShadowAlpha: Float,
    topCreaseColor: Color,
    bottomHighlightColor: Color,
): Modifier = drawWithContent {
    drawContent()
    val shadowHeightPx = GroupWalkieInlinePolicy.TOP_INNER_SHADOW_DP.dp.toPx()
    drawRect(
        brush =
            Brush.verticalGradient(
                0f to Color.Black.copy(alpha = topShadowAlpha),
                0.35f to Color.Black.copy(alpha = topShadowAlpha * 0.28f),
                1f to Color.Transparent,
                startY = 0f,
                endY = shadowHeightPx.coerceAtMost(size.height),
            )
    )
    drawLine(
        color = topCreaseColor,
        start = Offset(0f, 0.25.dp.toPx()),
        end = Offset(size.width, 0.25.dp.toPx()),
        strokeWidth = 0.6.dp.toPx(),
    )
    drawLine(
        color = bottomHighlightColor,
        start = Offset(0f, size.height - 0.25.dp.toPx()),
        end = Offset(size.width, size.height - 0.25.dp.toPx()),
        strokeWidth = 0.5.dp.toPx(),
    )
}

@Composable
internal fun GroupWalkieCollapsedLip(
    groupTitle: String,
    inkColor: Color,
    isPeeling: Boolean,
    onExpand: () -> Unit,
) {
    var dragAccum by remember { mutableFloatStateOf(0f) }
    val dragState = rememberDraggableState { delta ->
        dragAccum += delta
        if (GroupWalkieInlinePolicy.shouldExpandOnDrag(dragAccum)) {
            dragAccum = 0f
            onExpand()
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier =
            Modifier.fillMaxSize()
                .testTag("group-walkie-pullup-handle")
                .semantics {
                    role = Role.Button
                    contentDescription = "Pull up to talk to $groupTitle"
                }
                .draggable(
                    state = dragState,
                    orientation = Orientation.Vertical,
                    onDragStarted = { dragAccum = 0f },
                    onDragStopped = { dragAccum = 0f },
                )
                .clickable(onClick = onExpand)
                .padding(horizontal = 16.dp),
    ) {
        Icon(
            imageVector = Icons.Outlined.Mic,
            contentDescription = null,
            tint = inkColor.copy(alpha = if (isPeeling) 0.85f else 0.56f),
            modifier = Modifier.size(11.dp),
        )
        Text(
            text = "Pull up to talk",
            color = inkColor.copy(alpha = if (isPeeling) 0.88f else 0.58f),
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.2.sp,
            modifier = Modifier.padding(start = 5.dp),
        )
    }
}

internal data class WalkieUnderLayerColors(
    val isDark: Boolean,
    val background: Color,
    val waveAccent: Color,
    val incomingAccent: Color,
    val statusInk: Color,
    val idleInk: Color,
    val topShadowAlpha: Float,
    val topCreaseColor: Color,
    val bottomHighlightColor: Color,
)

internal fun resolveWalkieBannerColors(
    palette: VipiPalette,
    isRecording: Boolean,
    isEncrypting: Boolean,
    isIncomingPlaying: Boolean,
): WalkieUnderLayerColors {
    val isDark = palette.canvas.luminance() < 0.5f
    val background =
        when {
            isDark && isRecording -> Color(0xFF281619L)
            isDark && isIncomingPlaying -> Color(0xFF132220L)
            isDark && isEncrypting -> Color(0xFF221518L)
            isDark -> Color(0xFF181317L)
            isRecording -> Color(0xFFE7CFC2L)
            isIncomingPlaying -> Color(0xFFD8E4DEL)
            isEncrypting -> Color(0xFFE8D8CCL)
            else -> Color(0xFFEAE0D4L)
        }
    val waveAccent = if (isDark) Color(0xFFF28E6BL) else Color(0xFFC04833L)
    val idleInk = if (isDark) Color(0xFFB5A9A2L) else Color(0xFF5A4E44L)
    val statusInk =
        when {
            isRecording || isEncrypting -> if (isDark) Color(0xFFF6B196L) else Color(0xFF9F3826L)
            isIncomingPlaying -> palette.read
            else -> idleInk
        }
    return WalkieUnderLayerColors(
        isDark = isDark,
        background = background,
        waveAccent = waveAccent,
        incomingAccent = palette.read,
        statusInk = statusInk,
        idleInk = idleInk,
        topShadowAlpha = if (isDark) 0.34f else 0.14f,
        topCreaseColor = Color.Black.copy(alpha = if (isDark) 0.62f else 0.18f),
        bottomHighlightColor = Color.White.copy(alpha = if (isDark) 0.06f else 0.50f),
    )
}

internal data class WalkieStudioStageState(
    val isRecording: Boolean,
    val isHandsFree: Boolean,
    val isEncrypting: Boolean,
    val isIncomingPlaying: Boolean,
    val elapsedMs: Long,
    val statusLine: String,
    val amplitudeHistory: List<Float>,
    val motionEnabled: Boolean,
    val groupTitle: String,
)

@Composable
internal fun GroupWalkieStudioStage(
    state: WalkieStudioStageState,
    colors: WalkieUnderLayerColors,
    onBannerPressDown: () -> Boolean?,
    onBannerPressUp:
        (startedHandsFree: Boolean, releasedNormally: Boolean, holdDurationMs: Long) -> Unit,
) {
    val isRecording = state.isRecording
    val isHandsFree = state.isHandsFree
    val isEncrypting = state.isEncrypting
    val isIncomingPlaying = state.isIncomingPlaying
    val latestOnDown by rememberUpdatedState(onBannerPressDown)
    val latestOnUp by rememberUpdatedState(onBannerPressUp)
    val phaseRad = rememberWalkieWavePhase(state.motionEnabled)
    val bars =
        remember(state.amplitudeHistory, isRecording, isEncrypting, isIncomingPlaying, phaseRad) {
            GroupWalkieInlinePolicy.resolveBannerWaveformBars(
                history = state.amplitudeHistory,
                isRecording = isRecording,
                isEncrypting = isEncrypting,
                isIncomingPlaying = isIncomingPlaying,
                phaseRad = phaseRad,
            )
        }
    val trailingHint =
        when {
            isRecording && isHandsFree -> "Tap to send"
            isRecording -> "Release to send"
            else -> null
        }
    val timerText =
        if (isRecording) GroupWalkieInlinePolicy.formatBannerTimer(state.elapsedMs) else null
    val liveDotAlpha =
        if (isRecording && state.motionEnabled) {
            0.45f + 0.55f * ((sin(phaseRad * 2.5f) + 1f) * 0.5f)
        } else {
            1f
        }

    Box(modifier = Modifier.fillMaxSize().testTag("group-walkie-inline-stage")) {
        Column(
            modifier =
                Modifier.fillMaxSize()
                    .testTag("group-walkie-banner")
                    .semantics(mergeDescendants = true) {
                        role = Role.Button
                        contentDescription =
                            walkieBannerContentDescription(
                                state.groupTitle,
                                isRecording,
                                isHandsFree,
                                isEncrypting,
                            )
                        stateDescription =
                            walkieBannerStateDescription(
                                isRecording,
                                isHandsFree,
                                isEncrypting,
                                isIncomingPlaying,
                            )
                    }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val startedHandsFree = latestOnDown() ?: return@awaitEachGesture
                            val pressDownAtMs = SystemClock.uptimeMillis()
                            var released = false
                            try {
                                while (true) {
                                    val tracked =
                                        awaitPointerEvent(PointerEventPass.Initial)
                                            .changes
                                            .firstOrNull { it.id == down.id }
                                    if (tracked == null || !tracked.pressed) {
                                        released = true
                                        break
                                    }
                                    tracked.consume()
                                }
                            } finally {
                                val holdMs =
                                    (SystemClock.uptimeMillis() - pressDownAtMs).coerceAtLeast(0L)
                                latestOnUp(startedHandsFree, released, holdMs)
                            }
                        }
                    }
                    .padding(top = 10.dp, bottom = 8.dp)
        ) {
            GroupWalkieStudioHeader(
                isRecording = isRecording,
                isIncomingPlaying = isIncomingPlaying,
                statusLine = state.statusLine,
                trailingHint = trailingHint,
                timerText = timerText,
                statusColor = colors.statusInk,
                liveDotColor = colors.waveAccent,
                liveDotAlpha = liveDotAlpha,
                trailingColor = colors.idleInk.copy(alpha = 0.85f),
            )
            GroupWalkieStudioWaveform(
                bars = bars,
                isRecording = isRecording,
                isEncrypting = isEncrypting,
                isIncomingPlaying = isIncomingPlaying,
                isDark = colors.isDark,
                waveAccent = colors.waveAccent,
                incomingColor = colors.incomingAccent,
                idleColor = colors.idleInk,
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
        }
    }
}

@Composable
private fun rememberWalkieWavePhase(motionEnabled: Boolean): Float =
    if (motionEnabled) {
        rememberInfiniteTransition(label = "group-walkie-studio-motion")
            .animateFloat(
                initialValue = 0f,
                targetValue = (2.0 * PI).toFloat(),
                animationSpec =
                    infiniteRepeatable(
                        animation = tween(durationMillis = 2800, easing = LinearEasing),
                        repeatMode = RepeatMode.Restart,
                    ),
                label = "group-walkie-wave-phase",
            )
            .value
    } else {
        0.8f
    }

private fun walkieBannerContentDescription(
    groupTitle: String,
    isRecording: Boolean,
    isHandsFree: Boolean,
    isEncrypting: Boolean,
): String =
    when {
        isEncrypting -> "Sending walkie to $groupTitle"
        isRecording && isHandsFree -> "Stop and send walkie to $groupTitle"
        isRecording -> "Release to send walkie to $groupTitle"
        else -> "Tap or hold to talk to $groupTitle"
    }

private fun walkieBannerStateDescription(
    isRecording: Boolean,
    isHandsFree: Boolean,
    isEncrypting: Boolean,
    isIncomingPlaying: Boolean,
): String =
    when {
        isEncrypting -> "Sending"
        isRecording && isHandsFree -> "Recording hands-free"
        isRecording -> "Recording"
        isIncomingPlaying -> "Listening"
        else -> "Ready"
    }

@Composable
private fun GroupWalkieStudioHeader(
    isRecording: Boolean,
    isIncomingPlaying: Boolean,
    statusLine: String,
    trailingHint: String?,
    timerText: String?,
    statusColor: Color,
    liveDotColor: Color,
    liveDotAlpha: Float,
    trailingColor: Color,
) {
    var rowWidthPx by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    Box(
        modifier =
            Modifier.fillMaxWidth().height(20.dp).onSizeChanged { rowWidthPx = it.width.toFloat() }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                when {
                    isRecording ->
                        Box(
                            modifier =
                                Modifier.size(6.dp)
                                    .clip(CircleShape)
                                    .background(liveDotColor.copy(alpha = liveDotAlpha))
                                    .testTag("group-walkie-live-dot")
                        )
                    isIncomingPlaying ->
                        Box(
                            modifier =
                                Modifier.size(6.dp)
                                    .clip(CircleShape)
                                    .background(statusColor.copy(alpha = liveDotAlpha))
                        )
                    else ->
                        Icon(
                            imageVector = Icons.Outlined.Mic,
                            contentDescription = null,
                            tint = statusColor.copy(alpha = 0.85f),
                            modifier = Modifier.size(13.dp),
                        )
                }
                Text(
                    text = if (isRecording) "Live" else statusLine,
                    color = statusColor,
                    fontSize = 11.5.sp,
                    fontWeight = if (isRecording) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("group-walkie-speaker-indicator"),
                )
            }
            if (trailingHint != null) {
                Text(
                    text = trailingHint,
                    color = trailingColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
        if (timerText != null && rowWidthPx > 0f) {
            val playheadX = rowWidthPx * GroupWalkieInlinePolicy.PLAYHEAD_FRACTION
            val timerStartDp =
                with(density) { (playheadX - 18.dp.toPx()).coerceAtLeast(16.dp.toPx()).toDp() }
            Text(
                text = timerText,
                style =
                    TextStyle(
                        color = statusColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                        fontFeatureSettings = "tnum",
                    ),
                maxLines = 1,
                modifier =
                    Modifier.align(Alignment.CenterStart)
                        .padding(start = timerStartDp)
                        .testTag("group-walkie-timer"),
            )
        }
    }
}

@Composable
private fun GroupWalkieStudioWaveform(
    bars: List<Float>,
    isRecording: Boolean,
    isEncrypting: Boolean,
    isIncomingPlaying: Boolean,
    isDark: Boolean,
    waveAccent: Color,
    incomingColor: Color,
    idleColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.testTag("group-walkie-waveform")) {
        val count = bars.size
        if (count == 0) return@Canvas
        val step = size.width / count.toFloat()
        val barWidth = (step * 0.34f).coerceIn(1.1.dp.toPx(), 1.6.dp.toPx())
        val minTickHalf = 1.1.dp.toPx()
        val maxHalf = (size.height * 0.44f).coerceAtLeast(minTickHalf)
        val centerY = size.height * 0.5f
        val head =
            ((count - 1) * GroupWalkieInlinePolicy.PLAYHEAD_FRACTION).toInt().coerceIn(0, count - 1)
        val playheadX = (head + 0.5f) * step
        val dotRadius = 0.85.dp.toPx()

        bars.forEachIndexed { index, normalizedHeight ->
            val x = index * step + step * 0.5f
            val edgeFade = computeHorizontalEdgeFade(index, count, fadeLeftOnly = isRecording)
            if (isRecording && index > head) {
                drawCircle(
                    color = idleColor.copy(alpha = if (isDark) 0.22f else 0.20f),
                    radius = dotRadius,
                    center = Offset(x, centerY),
                )
            } else {
                val halfHeight = (maxHalf * normalizedHeight).coerceAtLeast(minTickHalf)
                val barColor =
                    resolveStudioBarColor(
                        isRecording = isRecording,
                        isEncrypting = isEncrypting,
                        isIncomingPlaying = isIncomingPlaying,
                        isDark = isDark,
                        edgeFade = edgeFade,
                        normalizedHeight = normalizedHeight,
                        waveAccent = waveAccent,
                        incomingColor = incomingColor,
                        idleColor = idleColor,
                    )
                drawLine(
                    color = barColor,
                    start = Offset(x, centerY - halfHeight),
                    end = Offset(x, centerY + halfHeight),
                    strokeWidth = barWidth,
                    cap = StrokeCap.Round,
                )
            }
        }

        drawStudioPlayheadNeedle(
            x = playheadX,
            height = size.height,
            isRecording = isRecording,
            isIncomingPlaying = isIncomingPlaying,
            isDark = isDark,
            waveAccent = waveAccent,
            idleColor = idleColor,
        )
    }
}

private fun computeHorizontalEdgeFade(index: Int, count: Int, fadeLeftOnly: Boolean): Float {
    val ramp = (count * 0.14f).coerceAtLeast(1f)
    val leftFade = (index / ramp).coerceIn(0.18f, 1f)
    if (fadeLeftOnly) return leftFade
    val rightFade = (((count - 1) - index) / ramp).coerceIn(0.18f, 1f)
    return minOf(leftFade, rightFade)
}

private fun resolveStudioBarColor(
    isRecording: Boolean,
    isEncrypting: Boolean,
    isIncomingPlaying: Boolean,
    isDark: Boolean,
    edgeFade: Float,
    normalizedHeight: Float,
    waveAccent: Color,
    incomingColor: Color,
    idleColor: Color,
): Color =
    when {
        isRecording -> {
            val strength = (0.58f + 0.42f * normalizedHeight) * edgeFade
            waveAccent.copy(alpha = strength.coerceIn(0.16f, 1.0f))
        }
        isEncrypting ->
            waveAccent.copy(
                alpha = ((0.28f + normalizedHeight * 0.85f) * edgeFade).coerceIn(0.14f, 0.82f)
            )
        isIncomingPlaying ->
            incomingColor.copy(
                alpha = ((0.50f + 0.45f * normalizedHeight) * edgeFade).coerceIn(0.18f, 0.94f)
            )
        else ->
            idleColor.copy(
                alpha = ((if (isDark) 0.42f else 0.36f) * edgeFade).coerceIn(0.10f, 0.48f)
            )
    }

private fun DrawScope.drawStudioPlayheadNeedle(
    x: Float,
    height: Float,
    isRecording: Boolean,
    isIncomingPlaying: Boolean,
    isDark: Boolean,
    waveAccent: Color,
    idleColor: Color,
) {
    if (isIncomingPlaying) return
    val needleColor =
        if (isRecording) waveAccent else idleColor.copy(alpha = if (isDark) 0.28f else 0.24f)
    val terminalRadius = if (isRecording) 2.4.dp.toPx() else 1.5.dp.toPx()
    val inset = terminalRadius + 0.5.dp.toPx()
    if (isRecording) {
        drawLine(
            color = waveAccent.copy(alpha = 0.16f),
            start = Offset(x, inset),
            end = Offset(x, height - inset),
            strokeWidth = 3.2.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
    drawLine(
        color = needleColor,
        start = Offset(x, inset),
        end = Offset(x, height - inset),
        strokeWidth = 1.dp.toPx(),
        cap = StrokeCap.Round,
    )
    drawCircle(color = needleColor, radius = terminalRadius, center = Offset(x, inset))
    drawCircle(color = needleColor, radius = terminalRadius, center = Offset(x, height - inset))
}
