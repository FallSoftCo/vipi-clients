package co.fallsoft.vipi.media

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

internal fun clampScrubFraction(raw: Float): Float =
    if (raw.isFinite()) raw.coerceIn(0f, 1f) else 0f

internal fun scrubFractionFromPointerX(pointerX: Float, widthPx: Float, rtl: Boolean): Float {
    if (!widthPx.isFinite() || widthPx <= 0f || !pointerX.isFinite()) return 0f
    val raw = (pointerX / widthPx).coerceIn(0f, 1f)
    return if (rtl) 1f - raw else raw
}

/**
 * Resolves the waveform bars for a voice note: cached real PCM/metering peaks if available,
 * otherwise an organic deterministic multi-harmonic speech envelope (never a flat line). Smoothly
 * cross-fades from fallback to real peaks when they arrive.
 */
@Composable
internal fun rememberVoiceWaveformBars(
    attachmentId: String?,
    durationMs: Long,
    motionEnabled: Boolean,
): List<Float> {
    val fallback =
        remember(attachmentId, durationMs) {
            deterministicSpeechWaveform(
                attachmentId = attachmentId ?: "voice-preview",
                durationMs = durationMs,
                barCount = VOICE_NOTE_WAVEFORM_BARS,
            )
        }
    val realPeaks = VoiceWaveformCache.get(attachmentId)
    var previousBars by remember(attachmentId) { mutableStateOf(fallback) }
    var targetBars by remember(attachmentId) { mutableStateOf(realPeaks ?: fallback) }
    val blend by
        animateFloatAsState(
            targetValue = if (realPeaks != null) 1f else 0f,
            animationSpec = spring(stiffness = Spring.StiffnessLow),
            label = "waveform-crossfade",
        )
    LaunchedEffect(realPeaks) {
        if (realPeaks != null) {
            previousBars = targetBars
            targetBars = realPeaks
        }
    }
    if (realPeaks == null) return fallback
    if (!motionEnabled || blend >= 0.999f) return realPeaks
    val t = blend.coerceIn(0f, 1f)
    return List(VOICE_NOTE_WAVEFORM_BARS) { i ->
        val a = previousBars.getOrElse(i) { VOICE_WAVEFORM_MIN_BAR }
        val b = realPeaks.getOrElse(i) { VOICE_WAVEFORM_MIN_BAR }
        (a + (b - a) * t).coerceIn(VOICE_WAVEFORM_MIN_BAR, VOICE_WAVEFORM_MAX_BAR)
    }
}

/**
 * Interactive 36-bar rounded waveform track replacing the flat `LinearProgressIndicator`. Preserves
 * `48.dp` accessible height, `LocalSwipeExclusionRegistry`, RTL tap/drag scrubbing,
 * `ProgressBarRangeInfo`, and `0.0%` idle CPU (living ripple runs strictly while `isPlaying &&
 * motionEnabled`).
 */
@Composable
internal fun VoiceNoteWaveformTrack(
    bars: List<Float>,
    progress: Float,
    enabled: Boolean,
    isPlaying: Boolean,
    motionEnabled: Boolean,
    onSeekFraction: (Float) -> Boolean,
    positionMs: Long = 0L,
    totalMs: Long = 0L,
    modifier: Modifier = Modifier,
) {
    val exclusions = LocalSwipeExclusionRegistry.current
    val exclusionKey = remember { Any() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val latestSeek by rememberUpdatedState(onSeekFraction)
    val clampedProgress = clampScrubFraction(progress)
    val scrubLabel = stringResource(R.string.voice_playback_scrub_label)
    val scrubState =
        if (totalMs > 0L) {
            "${DateUtils.formatElapsedTime(positionMs.coerceAtLeast(0L) / 1000)} / " +
                DateUtils.formatElapsedTime(totalMs / 1000)
        } else {
            "${(clampedProgress * 100f).toInt()}%"
        }
    DisposableEffect(exclusions, exclusionKey) {
        onDispose { exclusions?.unregister(exclusionKey) }
    }
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(48.dp)
                .semantics {
                    contentDescription = scrubLabel
                    stateDescription = scrubState
                    progressBarRangeInfo = ProgressBarRangeInfo(clampedProgress, 0f..1f)
                    if (enabled) {
                        setProgress { target -> latestSeek(clampScrubFraction(target)) }
                    }
                }
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) {
                        exclusions?.register(exclusionKey, coords.boundsInWindow())
                    }
                }
                .pointerInput(enabled, rtl) {
                    if (!enabled) return@pointerInput
                    detectTapGestures { offset ->
                        latestSeek(scrubFractionFromPointerX(offset.x, size.width.toFloat(), rtl))
                    }
                }
                .pointerInput(enabled, rtl) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        latestSeek(
                            scrubFractionFromPointerX(change.position.x, size.width.toFloat(), rtl)
                        )
                    }
                }
                .testTag("voice-playback-track"),
        contentAlignment = Alignment.Center,
    ) {
        WaveformBarsCanvas(
            bars = bars,
            progress = clampedProgress,
            isPlaying = isPlaying,
            motionEnabled = motionEnabled,
            barHeight = 30.dp,
            playedColor = MaterialTheme.colorScheme.primary,
            unplayedColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.24f),
            rtl = rtl,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun WaveformBarsCanvas(
    bars: List<Float>,
    progress: Float,
    isPlaying: Boolean,
    motionEnabled: Boolean,
    barHeight: Dp,
    playedColor: Color,
    unplayedColor: Color,
    rtl: Boolean,
    modifier: Modifier = Modifier,
) {
    val ripplePhase =
        if (isPlaying && motionEnabled) {
            val transition = rememberInfiniteTransition(label = "voice-waveform-ripple")
            val phase by
                transition.animateFloat(
                    initialValue = 0f,
                    targetValue = (2.0 * PI).toFloat(),
                    animationSpec =
                        infiniteRepeatable(
                            animation = tween(durationMillis = 1200, easing = LinearEasing),
                            repeatMode = RepeatMode.Restart,
                        ),
                    label = "ripple-phase",
                )
            phase
        } else {
            0f
        }
    val count = if (bars.isNotEmpty()) bars.size else VOICE_NOTE_WAVEFORM_BARS
    Canvas(modifier = modifier.height(barHeight)) {
        if (size.width <= 0f || size.height <= 0f || count <= 0) return@Canvas
        val slot = size.width / count
        val barWidth = (slot * 0.56f).coerceIn(2.dp.toPx(), 4.dp.toPx())
        val radius = CornerRadius(barWidth / 2f, barWidth / 2f)
        val centerY = size.height / 2f
        val minBarH = maxOf(barWidth, 3.dp.toPx())
        val playheadIndex = progress * count

        for (i in 0 until count) {
            val raw = bars.getOrElse(i) { VOICE_WAVEFORM_MIN_BAR }
            val distFromPlayhead = abs(i - playheadIndex)
            val rippleBoost =
                if (isPlaying && motionEnabled && distFromPlayhead < 3.5f) {
                    val envelope = 1f - (distFromPlayhead / 3.5f)
                    1f + 0.16f * envelope * sin(ripplePhase + i * 0.85f)
                } else {
                    1f
                }
            val heightPx = (raw * size.height * rippleBoost).coerceIn(minBarH, size.height)
            val visualIndex = if (rtl) (count - 1 - i) else i
            val x = visualIndex * slot + (slot - barWidth) / 2f
            val y = centerY - heightPx / 2f
            val played = (i + 0.5f) / count <= progress
            drawRoundRect(
                color = if (played) playedColor else unplayedColor,
                topLeft = Offset(x, y),
                size = Size(barWidth, heightPx),
                cornerRadius = radius,
            )
        }
    }
}

internal val LocalVoiceNotePlaybackController =
    staticCompositionLocalOf<VoiceNotePlaybackController?> { null }

@Composable
internal fun rememberVoiceNotePlaybackController(
    conversationKey: Any?,
    context: Context,
    motionEnabled: Boolean,
): VoiceNotePlaybackController {
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val controller =
        remember(conversationKey, context) {
            VoiceNotePlaybackController(context.applicationContext, scope)
        }
    DisposableEffect(lifecycle, controller) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) controller.pauseAndRelease()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            controller.dispose()
        }
    }
    LaunchedEffect(controller, controller.state, motionEnabled) {
        if (controller.state != VoiceNotePlayState.PLAYING) return@LaunchedEffect
        val pollDelayMs =
            if (motionEnabled) VOICE_PLAYBACK_POLL_MS else VOICE_PLAYBACK_REDUCED_POLL_MS
        var lastCheckpointMs = 0L
        while (isActive && controller.state == VoiceNotePlayState.PLAYING) {
            controller.samplePosition()
            val nowMs = System.currentTimeMillis()
            if (nowMs - lastCheckpointMs >= 3_000L) {
                lastCheckpointMs = nowMs
                controller.persistCheckpoint()
            }
            delay(pollDelayMs)
        }
    }
    return controller
}

/**
 * Persistent mini-player bar rendered when an active voice note scrolls off screen, upgraded with a
 * sleek interactive mini waveform strip replacing the flat `LinearProgressIndicator`.
 */
@Composable
internal fun VoiceNoteMiniPlayerBar(
    controller: VoiceNotePlaybackController,
    modifier: Modifier = Modifier,
    motionEnabled: Boolean = defaultMediaMotionEnabled(),
) {
    AnimatedVisibility(
        visible = controller.shouldShowMiniPlayer,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
        modifier = modifier,
    ) {
        val total = controller.effectiveDurationMs
        val progress =
            if (total > 0L) (controller.positionMs.toFloat() / total).coerceIn(0f, 1f) else 0f
        val isPlaying = controller.state == VoiceNotePlayState.PLAYING
        val speedLabel = VoiceNoteSpeedPolicy.label(controller.speed)
        val speedDesc = stringResource(R.string.voice_playback_speed_desc, speedLabel)
        val cycleSpeedAction = stringResource(R.string.voice_playback_speed_action)
        val activeId = controller.activeAttachmentId
        val bars = rememberVoiceWaveformBars(activeId, total, motionEnabled)
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl

        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth().testTag("voice-mini-player"),
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.systemBars
                            .union(WindowInsets.displayCutout)
                            .only(WindowInsetsSides.Horizontal)
                    )
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IconButton(
                        onClick = controller::toggleActive,
                        enabled = controller.state != VoiceNotePlayState.LOADING,
                        modifier = Modifier.size(48.dp),
                    ) {
                        if (controller.state == VoiceNotePlayState.LOADING) {
                            val label = stringResource(R.string.media_voice)
                            CircularProgressIndicator(
                                Modifier.size(18.dp).semantics { contentDescription = label },
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                contentDescription =
                                    stringResource(
                                        if (isPlaying) R.string.media_pause
                                        else R.string.media_open_voice
                                    ),
                            )
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text =
                                controller.activeSenderName?.takeIf { it.isNotBlank() }
                                    ?: stringResource(R.string.media_voice),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text =
                                DateUtils.formatElapsedTime(controller.positionMs / 1000) +
                                    " / " +
                                    DateUtils.formatElapsedTime(total / 1000),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clickable(
                                    role = Role.Button,
                                    onClickLabel = cycleSpeedAction,
                                    onClick = controller::cycleSpeed,
                                )
                                .semantics(mergeDescendants = true) {
                                    contentDescription = speedDesc
                                },
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                        ) {
                            Text(
                                text = speedLabel,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                    IconButton(
                        onClick = controller::stopAndClear,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.photo_close),
                        )
                    }
                }
                val miniScrubLabel = stringResource(R.string.voice_playback_scrub_label)
                val miniScrubState =
                    if (total > 0L) {
                        "${DateUtils.formatElapsedTime(controller.positionMs.coerceAtLeast(0L) / 1000)} / " +
                            DateUtils.formatElapsedTime(total / 1000)
                    } else {
                        "${(progress * 100f).toInt()}%"
                    }
                Box(
                    modifier =
                        Modifier.fillMaxWidth()
                            .defaultMinSize(minHeight = 44.dp)
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 4.dp)
                            .semantics {
                                contentDescription = miniScrubLabel
                                stateDescription = miniScrubState
                                progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f)
                                if (activeId != null && total > 0L) {
                                    setProgress { target ->
                                        controller.seekToFraction(
                                            activeId,
                                            clampScrubFraction(target),
                                            total,
                                        )
                                        true
                                    }
                                }
                            }
                            .pointerInput(activeId, total, rtl) {
                                if (activeId == null || total <= 0L) return@pointerInput
                                detectTapGestures { offset ->
                                    controller.seekToFraction(
                                        activeId,
                                        scrubFractionFromPointerX(
                                            offset.x,
                                            size.width.toFloat(),
                                            rtl,
                                        ),
                                        total,
                                    )
                                }
                            }
                            .pointerInput(activeId, total, rtl) {
                                if (activeId == null || total <= 0L) return@pointerInput
                                detectHorizontalDragGestures { change, _ ->
                                    change.consume()
                                    controller.seekToFraction(
                                        activeId,
                                        scrubFractionFromPointerX(
                                            change.position.x,
                                            size.width.toFloat(),
                                            rtl,
                                        ),
                                        total,
                                    )
                                }
                            }
                            .testTag("voice-mini-waveform"),
                    contentAlignment = Alignment.Center,
                ) {
                    WaveformBarsCanvas(
                        bars = bars,
                        progress = progress,
                        isPlaying = isPlaying,
                        motionEnabled = motionEnabled,
                        barHeight = 18.dp,
                        playedColor = MaterialTheme.colorScheme.primary,
                        unplayedColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f),
                        rtl = rtl,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
