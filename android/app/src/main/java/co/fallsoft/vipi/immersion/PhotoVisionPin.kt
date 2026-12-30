package co.fallsoft.vipi.immersion

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.pronunciation.ViewportSpeechMatcherCore
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

internal const val PHOTO_PIN_STAGGER_STEP_MS = 15
internal const val PHOTO_PIN_STAGGER_MAX_MS = 180
internal const val PHOTO_PIN_HOLD_SCALE = 1.05f
internal const val PHOTO_SPEAK_PULSE_CYCLE_MS = 900f

internal fun photoVisionPinStaggerDelayMs(index: Int, motionEnabled: Boolean): Int {
    if (!motionEnabled || index <= 0) return 0
    return (index * PHOTO_PIN_STAGGER_STEP_MS).coerceAtMost(PHOTO_PIN_STAGGER_MAX_MS)
}

internal data class PhotoSpeakPulse(val scale: Float, val alpha: Float)

internal fun photoVisionSpeakingPulse(
    elapsedMs: Float,
    speaking: Boolean,
    motionEnabled: Boolean,
): PhotoSpeakPulse {
    if (!speaking || !motionEnabled) return PhotoSpeakPulse(scale = 1f, alpha = 1f)
    val phase = ((elapsedMs / PHOTO_SPEAK_PULSE_CYCLE_MS) * 2.0 * Math.PI).toFloat()
    val wave = (0.5f * (1f + sin(phase))).coerceIn(0f, 1f)
    return PhotoSpeakPulse(scale = 1f + 0.18f * wave, alpha = 0.72f + 0.28f * wave)
}

/**
 * Translucent dark charcoal floating pill anchored over a detected object or OCR text block.
 *
 * Uses a `48dp` minimum invisible touch target while keeping the inner visual charcoal capsule
 * compact (~28-30dp height). Gestures mirror Vipi's message immersion contract:
 * - Tap: softly highlight bounding box + speak target-language label
 * - Long-press / hold: peek known-language meaning + phonetic reading until released
 * - Double-tap: switch native script <-> phonetic reading directly on the pin
 */
@Composable
internal fun PhotoVisionFloatingPin(
    pin: ResolvedPinLayout,
    resolved: ResolvedPhotoTag,
    showReading: Boolean,
    active: Boolean,
    speaking: Boolean,
    pinIndex: Int = 0,
    peeking: Boolean = false,
    motionEnabled: Boolean = rememberVipiMotionEnabled(),
    onMeasured: (IntSize) -> Unit,
    onTap: () -> Unit,
    onPeekStart: () -> Unit,
    onPeekEnd: () -> Unit,
    onTogglePeek: () -> Unit,
    onToggleReading: () -> Unit,
) {
    val view = LocalView.current
    val currentTap by rememberUpdatedState(onTap)
    val currentPeekStart by rememberUpdatedState(onPeekStart)
    val currentPeekEnd by rememberUpdatedState(onPeekEnd)
    val currentTogglePeek by rememberUpdatedState(onTogglePeek)
    val currentToggleReading by rememberUpdatedState(onToggleReading)
    val canToggleReading = resolved.hasAlternateReading

    var revealed by remember(pin.id) { mutableStateOf(false) }
    LaunchedEffect(pin.id, motionEnabled) {
        if (!revealed) {
            val delayMs = photoVisionPinStaggerDelayMs(pinIndex, motionEnabled)
            if (delayMs > 0) delay(delayMs.toLong())
            revealed = true
        }
    }
    val bloomScale by
        animateFloatAsState(
            targetValue = if (revealed || !motionEnabled) 1f else 0.86f,
            animationSpec = VipiMotion.snappySpec(motionEnabled),
            label = "PhotoPinBloomScale",
        )
    val bloomAlpha by
        animateFloatAsState(
            targetValue = if (revealed) 1f else 0f,
            animationSpec = VipiMotion.inkCrossfadeSpec(motionEnabled),
            label = "PhotoPinBloomAlpha",
        )

    var holding by remember(pin.id) { mutableStateOf(false) }
    val holdScale by
        animateFloatAsState(
            targetValue = if ((holding || peeking) && motionEnabled) PHOTO_PIN_HOLD_SCALE else 1f,
            animationSpec = VipiMotion.snappySpec(motionEnabled),
            label = "PhotoPinHoldScale",
        )

    var speakElapsedMs by remember(pin.id) { mutableFloatStateOf(0f) }
    LaunchedEffect(speaking, motionEnabled) {
        if (!speaking || !motionEnabled) {
            speakElapsedMs = 0f
            return@LaunchedEffect
        }
        var startNanos = 0L
        while (isActive) {
            withFrameNanos { now ->
                if (startNanos == 0L) startNanos = now
                speakElapsedMs = ((now - startNanos) / 1_000_000f) % PHOTO_SPEAK_PULSE_CYCLE_MS
            }
            delay(32)
        }
    }
    val speakPulse = photoVisionSpeakingPulse(speakElapsedMs, speaking, motionEnabled)

    val label = resolved.displayText(showReading)
    val accent = MaterialTheme.colorScheme.primary
    val pillBackground = if (active || speaking) Color(0xE6141418) else Color(0xCC141418)
    val borderColor = if (active || speaking) accent else Color.White.copy(alpha = 0.18f)
    val borderWidth = if (active || speaking) 1.5.dp else 1.dp

    val speakActionLabel = stringResource(R.string.photo_vision_action_speak)
    val peekActionLabel = stringResource(R.string.photo_vision_action_peek)
    val toggleReadingActionLabel = stringResource(R.string.photo_vision_action_toggle_reading)

    Box(
        modifier =
            Modifier.offset { IntOffset(pin.left.roundToInt(), pin.top.roundToInt()) }
                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                .onSizeChanged(onMeasured)
                .registerViewportSpeech(
                    id = "photo-pin:${pin.id}",
                    text = if (resolved.targetText == "•••") "" else resolved.targetText,
                    language = resolved.speakLanguage,
                    readingHint = resolved.readingText,
                    sourceKind = ViewportSpeechMatcherCore.SourceKind.PHOTO_VISION_TAG,
                    onReplay = if (resolved.targetText == "•••") null else ({ currentTap() }),
                )
                .graphicsLayer {
                    val combinedScale = bloomScale * holdScale
                    scaleX = combinedScale
                    scaleY = combinedScale
                    alpha = bloomAlpha
                }
                .pointerInput(pin.id, canToggleReading) {
                    detectTapGestures(
                        onTap = { currentTap() },
                        onDoubleTap =
                            if (canToggleReading) {
                                {
                                    VipiHaptics.scriptSwitchDoubleTap(view)
                                    currentToggleReading()
                                }
                            } else null,
                        onLongPress = {
                            VipiHaptics.immersionRevealHold(view)
                            currentPeekStart()
                        },
                        onPress = {
                            holding = true
                            try {
                                tryAwaitRelease()
                            } finally {
                                holding = false
                                currentPeekEnd()
                            }
                        },
                    )
                }
                .semantics(mergeDescendants = true) {
                    contentDescription =
                        if (resolved.knownText != label) "$label, ${resolved.knownText}" else label
                    val actions = mutableListOf<CustomAccessibilityAction>()
                    actions +=
                        CustomAccessibilityAction(speakActionLabel) {
                            currentTap()
                            true
                        }
                    actions +=
                        CustomAccessibilityAction(peekActionLabel) {
                            currentTogglePeek()
                            true
                        }
                    if (canToggleReading) {
                        actions +=
                            CustomAccessibilityAction(toggleReadingActionLabel) {
                                currentToggleReading()
                                true
                            }
                    }
                    customActions = actions
                }
                .testTag("photo-vision-pin-${pin.id}"),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier =
                Modifier.clip(CircleShape)
                    .background(pillBackground)
                    .border(borderWidth, borderColor, CircleShape)
                    .padding(horizontal = 10.dp, vertical = 5.dp)
                    .widthIn(max = 176.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            when {
                speaking ->
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.VolumeUp,
                        contentDescription = null,
                        tint = accent,
                        modifier =
                            Modifier.size(14.dp).graphicsLayer {
                                scaleX = speakPulse.scale
                                scaleY = speakPulse.scale
                                alpha = speakPulse.alpha
                            },
                    )
                resolved.tag.kind == PhotoVisionKind.TEXT ->
                    Icon(
                        imageVector = Icons.Outlined.TextFields,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.size(13.dp),
                    )
            }
            Text(
                text = label,
                color = Color.White,
                fontSize = 13.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Elevated frosted meaning + phonetic reading card shown while holding (or TalkBack-toggling) a
 * floating tag pill, placed using its actual measured size clamped inside `[safeTopPx,
 * safeBottomPx]`.
 */
@Composable
internal fun PhotoVisionPeekCard(
    visible: Boolean,
    pin: ResolvedPinLayout,
    resolved: ResolvedPhotoTag,
    containerWidthPx: Float,
    safeTopPx: Float,
    safeBottomPx: Float,
    motionEnabled: Boolean = rememberVipiMotionEnabled(),
    onDismiss: () -> Unit,
) {
    val density = LocalDensity.current
    var measuredSize by remember(pin.id, resolved) { mutableStateOf(IntSize.Zero) }
    val fallbackWidthPx = with(density) { 212.dp.toPx() }
    val fallbackHeightPx = with(density) { 78.dp.toPx() }
    val gapPx = with(density) { 8.dp.toPx() }
    val marginPx = with(density) { 16.dp.toPx() }

    val cardW = measuredSize.width.takeIf { it > 0 }?.toFloat() ?: fallbackWidthPx
    val cardH = measuredSize.height.takeIf { it > 0 }?.toFloat() ?: fallbackHeightPx

    val aboveY = pin.top - cardH - gapPx
    val belowY = pin.bottom + gapPx
    val rawY = if (aboveY >= safeTopPx) aboveY else belowY
    val maxY = (safeBottomPx - cardH).coerceAtLeast(safeTopPx)
    val yPx = rawY.coerceIn(safeTopPx, maxY)

    val maxX = (containerWidthPx - cardW - marginPx).coerceAtLeast(marginPx)
    val xPx = (pin.centerX - cardW * 0.5f).coerceIn(marginPx, maxX)

    Box(modifier = Modifier.offset { IntOffset(xPx.roundToInt(), yPx.roundToInt()) }) {
        AnimatedVisibility(
            visible = visible,
            enter =
                if (motionEnabled) {
                    scaleIn(VipiMotion.snappySpec(true), initialScale = 0.88f) +
                        fadeIn(VipiMotion.InkCrossfade)
                } else {
                    fadeIn(VipiMotion.ReducedFade)
                },
            exit =
                if (motionEnabled) {
                    scaleOut(VipiMotion.exitFastSpec(true), targetScale = 0.90f) +
                        fadeOut(VipiMotion.exitFastSpec(true))
                } else {
                    fadeOut(VipiMotion.ReducedFade)
                },
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xF016161C),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                shadowElevation = 10.dp,
                modifier =
                    Modifier.widthIn(min = 148.dp, max = 248.dp)
                        .onSizeChanged { measuredSize = it }
                        .clickable(onClick = onDismiss)
                        .testTag("photo-vision-peek-card"),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = resolved.targetText,
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (resolved.hasAlternateReading) {
                        Text(
                            text = requireNotNull(resolved.readingText),
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (resolved.knownText != resolved.targetText) {
                        Text(
                            text = resolved.knownText,
                            color = Color.White.copy(alpha = 0.82f),
                            fontSize = 13.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
