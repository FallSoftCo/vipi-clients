package co.fallsoft.vipi.immersion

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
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
import kotlin.math.roundToInt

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
    onMeasured: (IntSize) -> Unit,
    onTap: () -> Unit,
    onPeekStart: () -> Unit,
    onPeekEnd: () -> Unit,
    onTogglePeek: () -> Unit,
    onToggleReading: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val currentTap by rememberUpdatedState(onTap)
    val currentPeekStart by rememberUpdatedState(onPeekStart)
    val currentPeekEnd by rememberUpdatedState(onPeekEnd)
    val currentTogglePeek by rememberUpdatedState(onTogglePeek)
    val currentToggleReading by rememberUpdatedState(onToggleReading)
    val canToggleReading = resolved.hasAlternateReading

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
                .pointerInput(pin.id, canToggleReading) {
                    detectTapGestures(
                        onTap = { currentTap() },
                        onDoubleTap =
                            if (canToggleReading) {
                                { currentToggleReading() }
                            } else null,
                        onLongPress = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            currentPeekStart()
                        },
                        onPress = {
                            try {
                                tryAwaitRelease()
                            } finally {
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
                        modifier = Modifier.size(14.dp),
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
    pin: ResolvedPinLayout,
    resolved: ResolvedPhotoTag,
    containerWidthPx: Float,
    safeTopPx: Float,
    safeBottomPx: Float,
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

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xF016161C),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
        shadowElevation = 10.dp,
        modifier =
            Modifier.offset { IntOffset(xPx.roundToInt(), yPx.roundToInt()) }
                .widthIn(min = 148.dp, max = 248.dp)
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
