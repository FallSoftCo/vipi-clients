package co.fallsoft.vipi.immersion

import android.Manifest
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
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

internal val VOICE_MIRROR_SAGE = Color(0xFF4D9A6A)
internal val VOICE_MIRROR_AMBER = Color(0xFFE5921A)

@Composable
internal fun voiceMirrorInlineHighlight(candidateId: String): ViewportActiveHighlight? =
    ViewportVoiceMirrorController.activeHighlight?.takeIf { it.candidateId == candidateId }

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
 * Wraps any conversation bottom dock (`Chat | Plans | Media` + composer bar) so triple-tap Voice
 * Practice cleanly morphs (~280ms crossfade with subtle upward breath) the entire bottom dock into
 * the edge-to-edge [ViewportVoicePracticeBottomBar] — zero floating card, zero shadow!
 */
@Composable
internal fun ViewportVoicePracticeDockHost(
    modifier: Modifier = Modifier,
    normalDock: @Composable () -> Unit,
) {
    val owner = remember { Any() }
    val motionEnabled = rememberVipiMotionEnabled()
    DisposableEffect(owner) {
        ViewportVoiceMirrorController.registerBottomDockHost(owner)
        onDispose { ViewportVoiceMirrorController.unregisterBottomDockHost(owner) }
    }
    val practiceActive = ViewportVoiceMirrorController.showBottomPracticeBar
    AnimatedContent(
        targetState = practiceActive,
        modifier = modifier.fillMaxWidth(),
        transitionSpec = {
            if (!motionEnabled) {
                (fadeIn(tween(120)) togetherWith fadeOut(tween(100))).using(
                    SizeTransform(clip = false)
                )
            } else {
                (fadeIn(tween(240, easing = FastOutSlowInEasing)) +
                        slideInVertically(tween(280, easing = FastOutSlowInEasing)) { it / 4 })
                    .togetherWith(
                        fadeOut(tween(180, easing = FastOutSlowInEasing)) +
                            slideOutVertically(tween(220, easing = FastOutSlowInEasing)) { it / 5 }
                    )
                    .using(SizeTransform(clip = false))
            }
        },
        label = "voice-practice-bottom-dock-morph",
    ) { showPractice ->
        if (showPractice) {
            ViewportVoicePracticeBottomBar()
        } else {
            normalDock()
        }
    }
}

/**
 * Root overlay for Global Triple-Tap Voice Practice:
 * - Whisper-thin ambient edge wash while listening (live chat stays 100% crisp & scrollable).
 * - Graceful fallback edge-to-edge bottom bar ONLY when triggered on a non-composer screen (when no
 *   [ViewportVoicePracticeDockHost] is mounted).
 * - Full-bleed `Deep dive` acoustic stage when expanded.
 */
@Composable
internal fun ViewportVoiceMirrorHost(
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    if (!enabled) return
    val context = LocalContext.current
    val motionEnabled = rememberVipiMotionEnabled()
    val palette = vipiPalette()
    val phase = ViewportVoiceMirrorController.phase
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

    val showFallbackBar =
        ViewportVoiceMirrorController.showBottomPracticeBar &&
            !ViewportVoiceMirrorController.hasBottomDockHost
    var renderedExpanded by remember { mutableStateOf<ViewportActiveHighlight?>(null) }
    if (expanded != null) {
        renderedExpanded = expanded
    }
    BackHandler(enabled = expanded != null) { ViewportVoiceMirrorController.closeExpandedMirror() }

    Box(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = expanded == null && phase != ViewportMirrorPhase.IDLE,
            enter = fadeIn(tween(240, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(220, easing = FastOutSlowInEasing)),
            modifier = Modifier.fillMaxSize(),
        ) {
            ViewportBreathingEdgeWash(
                accent = palette.action,
                blush = palette.outgoing,
                isDark = palette.canvas.luminance() < 0.5f,
                rms = rms,
                motionEnabled = motionEnabled,
            )
        }
        AnimatedVisibility(
            visible = showFallbackBar,
            enter =
                fadeIn(tween(240, easing = FastOutSlowInEasing)) +
                    slideInVertically(tween(280, easing = FastOutSlowInEasing)) { it / 2 },
            exit =
                fadeOut(tween(180, easing = FastOutSlowInEasing)) +
                    slideOutVertically(tween(220, easing = FastOutSlowInEasing)) { it / 2 },
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
        ) {
            ViewportVoicePracticeBottomBar()
        }
        AnimatedVisibility(
            visible = expanded != null,
            enter =
                fadeIn(tween(260, easing = FastOutSlowInEasing)) +
                    scaleIn(
                        initialScale = 0.985f,
                        animationSpec = tween(260, easing = FastOutSlowInEasing),
                    ),
            exit =
                fadeOut(tween(240, easing = FastOutSlowInEasing)) +
                    scaleOut(
                        targetScale = 0.985f,
                        animationSpec = tween(240, easing = FastOutSlowInEasing),
                    ),
            modifier = Modifier.fillMaxSize(),
        ) {
            val activeTarget = expanded ?: renderedExpanded
            if (activeTarget != null) {
                ProsodyMirrorPracticeSheet(
                    phraseText = activeTarget.match.matchedText,
                    openReferenceAudio = { activeTarget.loadReferencePfd?.invoke() },
                    onPracticed = { activeTarget.onPracticed?.invoke(it) },
                    onDismiss = { ViewportVoiceMirrorController.closeExpandedMirror() },
                    targetLanguage = activeTarget.match.language,
                    initialCoachFeedback = activeTarget.feedback,
                    initialLearnerProsody = activeTarget.learnerProsody,
                    handleBack = false,
                )
            }
        }
    }
}

@Composable
private fun ViewportBreathingEdgeWash(
    accent: Color,
    blush: Color,
    isDark: Boolean,
    rms: Float,
    motionEnabled: Boolean,
) {
    val breath =
        if (motionEnabled) {
            val inf = rememberInfiniteTransition(label = "viewport-rim-breath")
            val v by
                inf.animateFloat(
                    initialValue = 0.0f,
                    targetValue = 1.0f,
                    animationSpec =
                        infiniteRepeatable(
                            tween(2100, easing = FastOutSlowInEasing),
                            RepeatMode.Reverse,
                        ),
                    label = "rim-phase",
                )
            v
        } else 0.5f
    val energy = (0.35f + breath * 0.30f + rms * 0.45f).coerceIn(0.30f, 1f)
    val edgeAlpha = (if (isDark) 0.14f else 0.16f) * energy
    Canvas(modifier = Modifier.fillMaxSize()) {
        drawRect(
            brush =
                Brush.verticalGradient(
                    0.0f to accent.copy(alpha = edgeAlpha * 0.65f),
                    0.10f to Color.Transparent,
                    0.78f to Color.Transparent,
                    0.92f to blush.copy(alpha = edgeAlpha * 0.50f),
                    1.0f to accent.copy(alpha = edgeAlpha * 0.85f),
                )
        )
    }
}

/**
 * Full-width edge-to-edge living acoustic bottom bar replacing the chat dock during Voice Practice.
 * Zero card, zero shadow, zero repeated sentence:
 * - Listening / Analyzing: entire width & height becomes a lush 4-ribbon ink-and-watercolor live
 *   waveform driven by mic RMS, with crisp plain copy `"Practice your pronunciation"` + bare `×`.
 * - Feedback: settles gracefully into a warm tinted paper wash showing ONLY status dot + plain
 *   verdict (`Sounds clear` or `Try "perro" again`) + bare `🔊` + `Deep dive` + bare `×`.
 */
@Composable
internal fun ViewportVoicePracticeBottomBar(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val palette = vipiPalette()
    val isDark = palette.canvas.luminance() < 0.5f
    val motionEnabled = rememberVipiMotionEnabled()
    val phase = ViewportVoiceMirrorController.phase
    val rms = ViewportVoiceMirrorController.liveRms
    val highlight = ViewportVoiceMirrorController.activeHighlight
    val notice = ViewportVoiceMirrorController.statusNotice
    val isListeningOrAnalyzing = phase != ViewportMirrorPhase.IDLE

    val toneTint =
        when (highlight?.feedback?.tone) {
            PronunciationV3Core.CoachTone.POLISH_ONE -> VOICE_MIRROR_AMBER
            PronunciationV3Core.CoachTone.CLEAR -> VOICE_MIRROR_SAGE
            else -> palette.action
        }
    val washColor =
        when {
            isListeningOrAnalyzing -> palette.canvas
            highlight?.feedback?.tone == PronunciationV3Core.CoachTone.POLISH_ONE ->
                if (isDark) Color(0xFF2B2014) else Color(0xFFFDF2DF)
            highlight?.feedback?.tone == PronunciationV3Core.CoachTone.CLEAR ->
                if (isDark) Color(0xFF17271E) else Color(0xFFE9F4EE)
            else -> palette.surface
        }

    val toggleOrRestartListening = {
        if (isListeningOrAnalyzing) {
            ViewportVoiceMirrorController.stopListening(clearHighlight = false)
        } else {
            ViewportVoiceMirrorController.startListening(context)
        }
    }

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .background(washColor)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = toggleOrRestartListening,
                )
                .testTag("viewport-voice-practice-bar")
    ) {
        HorizontalDivider(
            color =
                if (isListeningOrAnalyzing) palette.action.copy(alpha = 0.22f)
                else toneTint.copy(alpha = if (isDark) 0.30f else 0.28f),
            thickness = 0.75.dp,
            modifier = Modifier.align(Alignment.TopCenter),
        )
        // Edge-to-edge waveform extends beneath navigationBarsPadding() so there is zero seam.
        LivingAcousticWaveform(
            liveRms = if (isListeningOrAnalyzing) rms else 0f,
            isDark = isDark,
            motionEnabled = motionEnabled,
            settled = !isListeningOrAnalyzing,
            centerYFraction = if (isListeningOrAnalyzing) 0.70f else 0.80f,
            restingAmplitudeFraction = if (isListeningOrAnalyzing) 0.14f else 0.08f,
            surgeBoost = 0.85f,
            accentOverride = if (isListeningOrAnalyzing) null else toneTint,
            modifier = Modifier.matchParentSize(),
        )
        Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
            if (isListeningOrAnalyzing || highlight == null) {
                ListeningBarContent(
                    label =
                        when {
                            notice != null -> notice
                            phase == ViewportMirrorPhase.ANALYZING ->
                                stringResource(R.string.viewport_mirror_listening_short)
                            else -> stringResource(R.string.viewport_mirror_prompt)
                        },
                    onClose = {
                        ViewportVoiceMirrorController.dismissAll()
                    },
                )
            } else {
                FeedbackBarContent(
                    highlight = highlight,
                    accentDot = toneTint,
                    isDark = isDark,
                    onOpenDeepDive = {
                        ViewportVoiceMirrorController.openExpandedMirror(highlight)
                    },
                    onClose = {
                        ViewportVoiceMirrorController.dismissAll()
                    },
                )
            }
        }
    }
}

@Composable
private fun ListeningBarContent(
    label: String,
    onClose: () -> Unit,
) {
    val palette = vipiPalette()
    Column(modifier = Modifier.fillMaxWidth().heightIn(min = 122.dp)) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                color = palette.ink,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).testTag("viewport-voice-practice-prompt"),
            )
            Box(
                modifier =
                    Modifier.size(44.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onClose)
                        .testTag("viewport-voice-practice-close"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.grammar_close),
                    tint = palette.ink.copy(alpha = 0.80f),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun FeedbackBarContent(
    highlight: ViewportActiveHighlight,
    accentDot: Color,
    isDark: Boolean,
    onOpenDeepDive: () -> Unit,
    onClose: () -> Unit,
) {
    val palette = vipiPalette()
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = 76.dp)
                .padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(accentDot))
        Text(
            text = coachTipLine(highlight.feedback),
            color =
                if (highlight.feedback.tone == PronunciationV3Core.CoachTone.POLISH_ONE) {
                    if (isDark) HandmadeHighlighterColors.PolishInkDark
                    else HandmadeHighlighterColors.PolishInkLight
                } else palette.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).testTag("viewport-voice-practice-verdict"),
        )
        Text(
            text = stringResource(R.string.viewport_mirror_open_studio),
            color = palette.action,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier =
                Modifier.clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onOpenDeepDive)
                    .padding(horizontal = 8.dp, vertical = 10.dp)
                    .testTag("viewport-voice-practice-deepdive"),
        )
        Box(
            modifier =
                Modifier.size(40.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onClose)
                    .testTag("viewport-voice-practice-close"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.Close,
                contentDescription = stringResource(R.string.grammar_close),
                tint = palette.secondary,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

@Composable
internal fun coachTipLine(feedback: PronunciationV3Core.CoachFeedback): String {
    val word = feedback.focusWordText.orEmpty()
    return when (feedback.tipKind) {
        PronunciationV3Core.ArticulatoryTipKind.CLEAR_NATIVE_EAR,
        PronunciationV3Core.ArticulatoryTipKind.NATURAL_RHYTHM ->
            stringResource(R.string.coach_tip_clear_native_ear)
        PronunciationV3Core.ArticulatoryTipKind.GLOTTAL_CREAK_ADD,
        PronunciationV3Core.ArticulatoryTipKind.GLOTTAL_CREAK_SOFTEN,
        PronunciationV3Core.ArticulatoryTipKind.TONE_CONTOUR,
        PronunciationV3Core.ArticulatoryTipKind.LENGTH_HOLD,
        PronunciationV3Core.ArticulatoryTipKind.SOUND_CONTRAST ->
            if (word.isNotBlank()) stringResource(R.string.coach_tip_polish_word, word)
            else stringResource(R.string.coach_tip_speak_closer)
        PronunciationV3Core.ArticulatoryTipKind.SPEAK_CLOSER ->
            stringResource(R.string.coach_tip_speak_closer)
    }
}
