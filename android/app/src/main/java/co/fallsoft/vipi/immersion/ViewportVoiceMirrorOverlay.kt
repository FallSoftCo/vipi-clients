package co.fallsoft.vipi.immersion

import android.Manifest
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.pronunciation.PronunciationV3Core
import co.fallsoft.vipi.pronunciation.ViewportSpeechMatcherCore
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/**
 * Registers any visible target-language surface (chat bubble, voice-note caption, photo tag, reader
 * paragraph, grammar stage, composer lens, `"Me"` chip) into the global Viewport Voice Mirror so
 * triple-tapping anywhere matches spoken audio directly against what is on screen.
 */
internal fun Modifier.registerViewportSpeech(
    id: String,
    text: String,
    language: String,
    readingHint: String? = null,
    ipaHint: String? = null,
    sourceKind: ViewportSpeechMatcherCore.SourceKind =
        ViewportSpeechMatcherCore.SourceKind.CHAT_BUBBLE,
    hasReferenceAudio: Boolean = false,
    onReplay: (() -> Unit)? = null,
    loadReferencePfd: (suspend () -> ParcelFileDescriptor?)? = null,
    onPracticed: ((String) -> Unit)? = null,
): Modifier = composed {
    val rootView = LocalView.current
    DisposableEffect(id) {
        onDispose { ViewportVoiceMirrorController.unregisterCandidate(id) }
    }
    this.onGloballyPositioned { coords ->
        if (!coords.isAttached || text.isBlank()) {
            ViewportVoiceMirrorController.unregisterCandidate(id)
            return@onGloballyPositioned
        }
        val bounds = coords.boundsInWindow()
        val winH = max(1f, rootView.height.toFloat())
        val isOnScreen = bounds.bottom > 0f && bounds.top < winH
        if (!isOnScreen) {
            ViewportVoiceMirrorController.unregisterCandidate(id)
        } else {
            val centerY = ((bounds.top + bounds.bottom) * 0.5f / winH).toDouble().coerceIn(0.0, 1.0)
            ViewportVoiceMirrorController.registerCandidate(
                RegisteredViewportItem(
                    candidate =
                        ViewportSpeechMatcherCore.VisibleSpeechCandidate(
                            id = id,
                            text = text,
                            language = language,
                            centerYNormalized = centerY,
                            readingHint = readingHint,
                            ipaHint = ipaHint,
                            hasReferenceAudio = hasReferenceAudio,
                            sourceKind = sourceKind,
                        ),
                    onReplay = onReplay,
                    loadReferencePfd = loadReferencePfd,
                    onPracticed = onPracticed,
                )
            )
        }
    }
}

/**
 * Non-consuming root-window triple-tap detector (`PointerEventPass.Initial`): never blocks
 * scrolling, swipes, taps, or double-taps, ignores active IME/system edge zones, and triggers
 * [ViewportVoiceMirrorController.toggleFromTripleTap] on 3 rapid single-finger taps.
 */
private class TripleTapTracker(
    private val maxSlopPx: Float,
    private val topEdgePx: Float,
    private val bottomEdgePx: Float,
) {
    private var tapCount = 0
    private var lastTapTime = 0L
    private var lastTapPos = Offset.Zero
    private var downPos = Offset.Zero
    private var downTime = 0L
    private var multiTouchSeen = false

    fun onMultiTouch() {
        multiTouchSeen = true
        tapCount = 0
    }

    fun onDown(pos: Offset, now: Long) {
        multiTouchSeen = false
        downPos = pos
        downTime = now
    }

    fun onUp(pos: Offset, now: Long, windowHeight: Float): Double? {
        val moved = hypot((pos.x - downPos.x).toDouble(), (pos.y - downPos.y).toDouble())
        val validZone = pos.y > topEdgePx && pos.y < (windowHeight - bottomEdgePx)
        if (multiTouchSeen || moved >= maxSlopPx || (now - downTime) >= 260L || !validZone) {
            tapCount = 0
            return null
        }
        val distPrev = hypot((pos.x - lastTapPos.x).toDouble(), (pos.y - lastTapPos.y).toDouble())
        val withinWindow = (now - lastTapTime) <= ViewportSpeechMatcherCore.TRIPLE_TAP_WINDOW_MS
        tapCount =
            if (tapCount > 0 && withinWindow && distPrev < maxSlopPx * 1.4) tapCount + 1 else 1
        lastTapTime = now
        lastTapPos = pos
        if (tapCount < 3) return null
        tapCount = 0
        return (pos.y / max(1f, windowHeight)).toDouble().coerceIn(0.0, 1.0)
    }
}

internal fun Modifier.globalTripleTapVoiceMirror(enabled: Boolean = true): Modifier = composed {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val imeOpen = WindowInsets.ime.getBottom(density) > 0
    if (!enabled || imeOpen) return@composed this

    val tracker =
        remember(density) {
            TripleTapTracker(
                maxSlopPx = with(density) { 44.dp.toPx() },
                topEdgePx = with(density) { 72.dp.toPx() },
                bottomEdgePx = with(density) { 88.dp.toPx() },
            )
        }

    this.pointerInput(context, view, imeOpen, tracker) {
        awaitPointerEventScope {
            while (true) {
                val changes = awaitPointerEvent(PointerEventPass.Initial).changes
                if (ViewportVoiceMirrorController.expandedMirrorTarget != null) {
                    tracker.onMultiTouch()
                    continue
                }
                if (changes.size > 1) {
                    tracker.onMultiTouch()
                    continue
                }
                val change = changes.firstOrNull() ?: continue
                val now = SystemClock.uptimeMillis()
                if (change.changedToDownIgnoreConsumed()) {
                    tracker.onDown(change.position, now)
                } else if (change.changedToUpIgnoreConsumed()) {
                    val anchorY = tracker.onUp(change.position, now, size.height.toFloat())
                    if (anchorY != null) {
                        VipiHaptics.voiceLockSnap(view)
                        ViewportVoiceMirrorController.toggleFromTripleTap(context, anchorY)
                    }
                }
            }
        }
    }
}

/**
 * Zero-modal root overlay for the Global Triple-Tap Viewport Voice Mirror:
 * - Whisper-thin breathing ambient edge glow (screen stays 100% live and scrollable).
 * - Compact translucent bottom pill showing live voice wave while listening or calm 1-line
 *   articulatory whisper tip when a visible phrase matches.
 * - Optional tap on `"Mirror"` expands the bespoke Vipi Living Sound Mirror stage.
 */
@Composable
internal fun ViewportVoiceMirrorHost(
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    if (!enabled) return
    val context = LocalContext.current
    val view = LocalView.current
    val palette = vipiPalette()
    val motionEnabled = rememberVipiMotionEnabled()
    val phase = ViewportVoiceMirrorController.phase
    val highlight = ViewportVoiceMirrorController.activeHighlight
    val notice = ViewportVoiceMirrorController.statusNotice
    val expanded = ViewportVoiceMirrorController.expandedMirrorTarget
    val rms = ViewportVoiceMirrorController.liveRms

    val permLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            ViewportVoiceMirrorController.onMicPermissionResult(context, granted)
        }
    LaunchedEffect(ViewportVoiceMirrorController.pendingPermissionRequest) {
        if (ViewportVoiceMirrorController.pendingPermissionRequest) {
            permLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    DisposableEffect(Unit) {
        onDispose { ViewportVoiceMirrorController.stopListening(clearHighlight = false) }
    }

    val isVisible = phase != ViewportMirrorPhase.IDLE || highlight != null || notice != null
    Box(modifier = modifier.fillMaxSize()) {
        if (phase != ViewportMirrorPhase.IDLE) {
            ViewportBreathingRimGlow(
                accent = palette.action,
                rms = rms,
                motionEnabled = motionEnabled,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
        AnimatedVisibility(
            visible = isVisible,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier =
                Modifier.align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            ViewportFloatingWhisperPill(
                phase = phase,
                rms = rms,
                highlight = highlight,
                notice = notice,
                motionEnabled = motionEnabled,
                onReplay = { highlight?.onReplay?.invoke() },
                onExpandMirror = {
                    if (highlight != null) {
                        VipiHaptics.selectionTick(view)
                        ViewportVoiceMirrorController.openExpandedMirror(highlight)
                    }
                },
                onClose = {
                    VipiHaptics.selectionTick(view)
                    ViewportVoiceMirrorController.dismissAll()
                },
            )
        }
    }

    if (expanded != null) {
        ProsodyMirrorPracticeSheet(
            phraseText = expanded.match.matchedText,
            openReferenceAudio = { expanded.loadReferencePfd?.invoke() },
            onPracticed = { expanded.onPracticed?.invoke(it) },
            onDismiss = { ViewportVoiceMirrorController.closeExpandedMirror() },
            targetLanguage = expanded.match.language,
            initialCoachFeedback = expanded.feedback,
            initialLearnerProsody = expanded.learnerProsody,
        )
    }
}

@Composable
private fun ViewportBreathingRimGlow(
    accent: Color,
    rms: Float,
    motionEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val breath =
        if (motionEnabled) {
            val inf = rememberInfiniteTransition(label = "viewport-rim-breath")
            val v by
                inf.animateFloat(
                    initialValue = 0.22f,
                    targetValue = 0.44f,
                    animationSpec =
                        infiniteRepeatable(tween(1900, easing = LinearEasing), RepeatMode.Reverse),
                    label = "rim-alpha",
                )
            v
        } else 0.28f
    val alpha = (breath + rms * 0.28f).coerceIn(0.18f, 0.62f)
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(92.dp)
                .background(
                    Brush.verticalGradient(
                        colors =
                            listOf(
                                Color.Transparent,
                                accent.copy(alpha = alpha * 0.55f),
                                accent.copy(alpha = alpha),
                            )
                    )
                )
    )
}

@Composable
private fun ViewportFloatingWhisperPill(
    phase: ViewportMirrorPhase,
    rms: Float,
    highlight: ViewportActiveHighlight?,
    notice: String?,
    motionEnabled: Boolean,
    onReplay: () -> Unit,
    onExpandMirror: () -> Unit,
    onClose: () -> Unit,
) {
    val palette = vipiPalette()
    val accentDot =
        when (highlight?.feedback?.tone) {
            PronunciationV3Core.CoachTone.POLISH_ONE -> Color(0xFFD98A2B)
            PronunciationV3Core.CoachTone.RETRY_QUIET -> palette.secondary
            else -> Color(0xFF4D9A6A)
        }
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = palette.surface.copy(alpha = 0.96f),
        border = BorderStroke(0.75.dp, palette.separator),
        shadowElevation = 10.dp,
        modifier = Modifier.widthIn(max = 420.dp).testTag("viewport-voice-mirror-pill"),
    ) {
        val primaryText =
            when {
                notice != null -> notice
                highlight != null -> coachTipLine(highlight.feedback)
                phase == ViewportMirrorPhase.ANALYZING ->
                    stringResource(R.string.viewport_mirror_listening_short)
                else -> stringResource(R.string.viewport_mirror_prompt)
            }
        if (highlight != null) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(accentDot))
                    Text(
                        text = primaryText,
                        color = palette.ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 18.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier =
                            Modifier.size(30.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button, onClick = onClose),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.grammar_close),
                            tint = palette.secondary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                Row(
                    modifier = Modifier.padding(start = 17.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = wordSafeWhisperPhrase(highlight.match.matchedText),
                        color = palette.secondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (highlight.onReplay != null) {
                        Box(
                            modifier =
                                Modifier.size(34.dp)
                                    .clip(CircleShape)
                                    .background(palette.canvas)
                                    .clickable(role = Role.Button, onClick = onReplay),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.VolumeUp,
                                contentDescription =
                                    stringResource(R.string.prosody_mirror_listen_only),
                                tint = palette.ink,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = palette.action.copy(alpha = 0.13f),
                        modifier = Modifier.clickable(role = Role.Button, onClick = onExpandMirror),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                Icons.Outlined.GraphicEq,
                                contentDescription = null,
                                tint = palette.action,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = stringResource(R.string.viewport_mirror_open_studio),
                                color = palette.action,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                LiveInkWaveBars(rms = rms, color = palette.action, motionEnabled = motionEnabled)
                Text(
                    text = primaryText,
                    color = palette.ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Box(
                    modifier =
                        Modifier.size(30.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.grammar_close),
                        tint = palette.secondary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

internal fun wordSafeWhisperPhrase(raw: String, maxChars: Int = 56): String {
    val trimmed = raw.trim()
    if (trimmed.length <= maxChars) return trimmed
    val prefix = trimmed.substring(0, maxChars)
    val lastSpace = prefix.indexOfLast { it.isWhitespace() }
    val cut = if (lastSpace > 0) prefix.substring(0, lastSpace).trimEnd() else prefix
    return "$cut…"
}

@Composable
private fun LiveInkWaveBars(rms: Float, color: Color, motionEnabled: Boolean) {
    val phase =
        if (motionEnabled) {
            val inf = rememberInfiniteTransition(label = "ink-wave-phase")
            val p by
                inf.animateFloat(
                    initialValue = 0f,
                    targetValue = 6.2831855f,
                    animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing)),
                    label = "wave-t",
                )
            p
        } else 0f
    Canvas(modifier = Modifier.width(28.dp).height(18.dp)) {
        val bars = 5
        val barW = size.width / (bars * 1.9f)
        val gap = (size.width - bars * barW) / (bars - 1)
        for (i in 0 until bars) {
            val wave = 0.25f + 0.25f * sin(phase + i * 0.9f)
            val hFrac = (wave + rms * (0.65f - kotlin.math.abs(i - 2) * 0.1f)).coerceIn(0.2f, 1f)
            val barH = size.height * hFrac
            val x = i * (barW + gap)
            drawRoundRect(
                color = color,
                topLeft = Offset(x, (size.height - barH) * 0.5f),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(barW, barW),
            )
        }
    }
}

@Composable
internal fun coachTipLine(feedback: PronunciationV3Core.CoachFeedback): String {
    val word = feedback.focusWordText.orEmpty()
    return when (feedback.tipKind) {
        PronunciationV3Core.ArticulatoryTipKind.CLEAR_NATIVE_EAR ->
            stringResource(R.string.coach_tip_clear_native_ear)
        PronunciationV3Core.ArticulatoryTipKind.NATURAL_RHYTHM ->
            stringResource(R.string.coach_tip_natural_rhythm)
        PronunciationV3Core.ArticulatoryTipKind.GLOTTAL_CREAK_ADD ->
            stringResource(R.string.coach_tip_glottal_creak, word)
        PronunciationV3Core.ArticulatoryTipKind.GLOTTAL_CREAK_SOFTEN ->
            stringResource(R.string.coach_tip_tone_contour, word)
        PronunciationV3Core.ArticulatoryTipKind.TONE_CONTOUR ->
            stringResource(R.string.coach_tip_tone_contour, word)
        PronunciationV3Core.ArticulatoryTipKind.LENGTH_HOLD ->
            stringResource(R.string.coach_tip_length_hold, word)
        PronunciationV3Core.ArticulatoryTipKind.SOUND_CONTRAST ->
            stringResource(R.string.coach_tip_polish_word, word)
        PronunciationV3Core.ArticulatoryTipKind.SPEAK_CLOSER ->
            stringResource(R.string.coach_tip_speak_closer)
    }
}
