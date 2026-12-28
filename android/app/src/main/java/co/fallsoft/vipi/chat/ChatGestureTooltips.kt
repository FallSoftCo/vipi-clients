package co.fallsoft.vipi.chat

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.languageName
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette

internal enum class TooltipCaretEdge {
    TOP,
    BOTTOM,
}

/**
 * True anchored speech-tooltip silhouette with a crisp triangular pointer caret merged seamlessly
 * into either its top edge (pointing up at a message bubble) or bottom edge (pointing down toward
 * the revealed message).
 */
internal class AnchoredPointerTooltipShape(
    private val caretEdge: TooltipCaretEdge,
    private val caretOffsetPx: Float,
    private val cornerRadius: Dp = 16.dp,
    private val caretWidth: Dp = 18.dp,
    private val caretHeight: Dp = 10.dp,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val caretW = with(density) { caretWidth.toPx() }
        val caretH = with(density) { caretHeight.toPx() }
        val edgePad = with(density) { 4.dp.toPx() }
        val rawRadius = with(density) { cornerRadius.toPx() }
        val bodyH = (size.height - caretH).coerceAtLeast(0f)
        val r = minOf(rawRadius, minOf(size.width, bodyH) / 2f).coerceAtLeast(0f)
        val topY = if (caretEdge == TooltipCaretEdge.TOP) caretH else 0f
        val bottomY =
            if (caretEdge == TooltipCaretEdge.BOTTOM) size.height - caretH else size.height
        val halfCaret = caretW / 2f
        val minCaretX = r + halfCaret + edgePad
        val maxCaretX = (size.width - r - halfCaret - edgePad).coerceAtLeast(minCaretX)
        val cx = caretOffsetPx.coerceIn(minCaretX, maxCaretX)

        val path =
            Path().apply {
                moveTo(r, topY)
                if (caretEdge == TooltipCaretEdge.TOP) {
                    lineTo(cx - halfCaret, topY)
                    lineTo(cx, 0f)
                    lineTo(cx + halfCaret, topY)
                }
                lineTo(size.width - r, topY)
                arcTo(
                    rect = Rect(size.width - 2f * r, topY, size.width, topY + 2f * r),
                    startAngleDegrees = -90f,
                    sweepAngleDegrees = 90f,
                    forceMoveTo = false,
                )
                lineTo(size.width, bottomY - r)
                arcTo(
                    rect = Rect(size.width - 2f * r, bottomY - 2f * r, size.width, bottomY),
                    startAngleDegrees = 0f,
                    sweepAngleDegrees = 90f,
                    forceMoveTo = false,
                )
                if (caretEdge == TooltipCaretEdge.BOTTOM) {
                    lineTo(cx + halfCaret, bottomY)
                    lineTo(cx, size.height)
                    lineTo(cx - halfCaret, bottomY)
                }
                lineTo(r, bottomY)
                arcTo(
                    rect = Rect(0f, bottomY - 2f * r, 2f * r, bottomY),
                    startAngleDegrees = 90f,
                    sweepAngleDegrees = 90f,
                    forceMoveTo = false,
                )
                lineTo(0f, topY + r)
                arcTo(
                    rect = Rect(0f, topY, 2f * r, topY + 2f * r),
                    startAngleDegrees = 180f,
                    sweepAngleDegrees = 90f,
                    forceMoveTo = false,
                )
                close()
            }
        return Outline.Generic(path)
    }
}

private data class GestureTooltipCopy(
    val icon: ImageVector,
    val headline: String,
    val body: String,
    val progress: String,
)

@Composable
private fun tooltipCopyFor(
    step: GestureDiscoveryStep,
    nativeLanguageName: String,
): GestureTooltipCopy =
    when (step) {
        GestureDiscoveryStep.TAP_TO_HEAR ->
            GestureTooltipCopy(
                icon = Icons.AutoMirrored.Rounded.VolumeUp,
                headline = stringResource(R.string.gesture_tooltip_tap_headline),
                body = stringResource(R.string.gesture_tooltip_tap_body),
                progress = "1 / 3",
            )
        GestureDiscoveryStep.HOLD_TO_PEEK ->
            GestureTooltipCopy(
                icon = Icons.Rounded.TouchApp,
                headline =
                    stringResource(R.string.gesture_tooltip_hold_headline, nativeLanguageName),
                body = stringResource(R.string.gesture_tooltip_hold_body),
                progress = "2 / 3",
            )
        GestureDiscoveryStep.PINCH_FOR_GRAMMAR ->
            GestureTooltipCopy(
                icon = Icons.Rounded.OpenInFull,
                headline = stringResource(R.string.gesture_tooltip_pinch_headline),
                body = stringResource(R.string.gesture_tooltip_pinch_body),
                progress = "3 / 3",
            )
    }

@Composable
private fun resolveNativeLanguageLabel(nativeLanguageCode: String): String {
    val fallback = stringResource(R.string.gesture_tooltip_your_language)
    return remember(nativeLanguageCode, fallback) {
        runCatching { languageName(nativeLanguageCode) }
            .getOrDefault("")
            .trim()
            .ifEmpty { fallback }
    }
}

/**
 * High-contrast pointer-caret tooltip physically anchored directly beneath the latest eligible
 * foreign message bubble. Teaches one gesture at a time (`1 / 3` → `2 / 3` → `3 / 3`), never stacks
 * on top of `DeepImmersionTooltipCard`, and permanently retires each step the moment the user
 * performs the gesture.
 */
@Composable
internal fun AnchoredGestureTooltip(
    coach: GestureDiscoveryCoach,
    gestures: FullMessageGestures,
    nativeLanguageCode: String,
    deepTooltipVisible: Boolean,
    composing: Boolean,
    voiceActive: Boolean,
    onOpenGuide: () -> Unit,
    modifier: Modifier = Modifier,
    outgoing: Boolean = false,
) {
    val motionEnabled = rememberVipiMotionEnabled()
    val layoutDirection = LocalLayoutDirection.current
    val isRtl = layoutDirection == LayoutDirection.Rtl
    val density = LocalDensity.current
    val palette = vipiPalette()
    val view = LocalView.current
    val activeStep =
        coach.activeAnchoredStep(
            deepImmersionTooltipVisible = deepTooltipVisible,
            composing = composing,
            voiceActive = voiceActive,
            revealing = gestures.meaning,
            hasEligibleForeignMessage = true,
        )
    val nativeLanguageName = resolveNativeLanguageLabel(nativeLanguageCode)
    var measuredWidthPx by remember { mutableFloatStateOf(with(density) { 312.dp.toPx() }) }
    val caretInsetPx = with(density) { 42.dp.toPx() }
    val minEdgePx = with(density) { 32.dp.toPx() }
    val enterTransition =
        if (motionEnabled) {
            fadeIn(VipiMotion.snappySpec(true)) +
                scaleIn(
                    initialScale = 0.94f,
                    transformOrigin = TransformOrigin(if (isRtl) 1f else 0f, 0f),
                    animationSpec = VipiMotion.snappySpec(true),
                ) +
                slideInVertically(animationSpec = VipiMotion.snappyIntOffset(true)) { -it / 6 }
        } else fadeIn(VipiMotion.fadeSpec(false))
    val exitTransition =
        if (motionEnabled) {
            fadeOut(VipiMotion.exitFastSpec(true)) +
                scaleOut(
                    targetScale = 0.96f,
                    transformOrigin = TransformOrigin(if (isRtl) 1f else 0f, 0f),
                    animationSpec = VipiMotion.exitFastSpec(true),
                )
        } else fadeOut(VipiMotion.fadeSpec(false))

    AnimatedVisibility(
        visible = activeStep != null,
        enter = enterTransition,
        exit = exitTransition,
        modifier = modifier,
    ) {
        val step = activeStep ?: return@AnimatedVisibility
        val copy = tooltipCopyFor(step, nativeLanguageName)
        val caretX =
            computeTooltipCaretOffsetPx(
                tooltipWidthPx = measuredWidthPx,
                insetPx = caretInsetPx,
                isRtl = isRtl,
                outgoing = outgoing,
                minEdgePx = minEdgePx,
            )
        val shape =
            remember(caretX) {
                AnchoredPointerTooltipShape(
                    caretEdge = TooltipCaretEdge.TOP,
                    caretOffsetPx = caretX,
                )
            }
        val iconPulse = rememberTooltipIconPulse(motionEnabled)

        AnchoredGestureTooltipCard(
            copy = copy,
            shape = shape,
            outgoing = outgoing,
            iconPulse = iconPulse,
            onMeasuredWidth = { measuredWidthPx = it },
            onDismiss = {
                VipiHaptics.selectionTick(view)
                coach.dismiss()
            },
            onOpenGuide = {
                VipiHaptics.selectionTick(view)
                onOpenGuide()
            },
        )
    }
}

@Composable
private fun rememberTooltipIconPulse(motionEnabled: Boolean): Float {
    if (!motionEnabled) return 1f
    val transition = rememberInfiniteTransition(label = "gesture-tooltip-icon")
    val scale by
        transition.animateFloat(
            initialValue = 1f,
            targetValue = 1.09f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(durationMillis = 900),
                    repeatMode = RepeatMode.Reverse,
                ),
            label = "gesture-tooltip-icon-scale",
        )
    return scale
}

@Composable
private fun AnchoredGestureTooltipCard(
    copy: GestureTooltipCopy,
    shape: Shape,
    outgoing: Boolean,
    iconPulse: Float,
    onMeasuredWidth: (Float) -> Unit,
    onDismiss: () -> Unit,
    onOpenGuide: () -> Unit,
) {
    val palette = vipiPalette()
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 4.dp),
        horizontalArrangement = if (outgoing) Arrangement.End else Arrangement.Start,
    ) {
        Box(
            modifier =
                Modifier.widthIn(max = 324.dp)
                    .onSizeChanged { onMeasuredWidth(it.width.toFloat()) }
                    .shadow(elevation = 10.dp, shape = shape, clip = false)
                    .clip(shape)
                    .background(palette.ink, shape)
                    .border(1.5.dp, palette.action.copy(alpha = 0.85f), shape)
                    .testTag("gesture-coach-tooltip")
        ) {
            Column(
                modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 20.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier.padding(top = 2.dp)
                                .size(34.dp)
                                .graphicsLayer {
                                    scaleX = iconPulse
                                    scaleY = iconPulse
                                }
                                .background(palette.canvas, CircleShape),
                    ) {
                        Icon(
                            imageVector = copy.icon,
                            contentDescription = null,
                            tint = palette.ink,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f).padding(top = 1.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = copy.progress,
                            style =
                                MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum",
                                ),
                            color = palette.canvas.copy(alpha = 0.85f),
                            modifier =
                                Modifier.background(
                                        palette.canvas.copy(alpha = 0.16f),
                                        RoundedCornerShape(999.dp),
                                    )
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                        Text(
                            text = copy.headline,
                            style =
                                MaterialTheme.typography.titleSmall.copy(
                                    fontSize = 15.5.sp,
                                    lineHeight = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                            color = palette.canvas,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(
                            text = copy.body,
                            style =
                                MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 13.5.sp,
                                    lineHeight = 18.sp,
                                ),
                            color = palette.canvas.copy(alpha = 0.90f),
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(48.dp).testTag("gesture-coach-close-button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.hold_hint_dismiss),
                            tint = palette.canvas.copy(alpha = 0.85f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                AnchoredGestureTooltipActions(onDismiss = onDismiss, onOpenGuide = onOpenGuide)
            }
        }
    }
}

@Composable
private fun AnchoredGestureTooltipActions(
    onDismiss: () -> Unit,
    onOpenGuide: () -> Unit,
) {
    val palette = vipiPalette()
    Row(
        modifier = Modifier.padding(end = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            onClick = onDismiss,
            shape = RoundedCornerShape(999.dp),
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = palette.canvas,
                    contentColor = palette.ink,
                ),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            modifier = Modifier.heightIn(min = 48.dp).testTag("gesture-coach-dismiss-button"),
        ) {
            Text(
                text = stringResource(R.string.got_it),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            )
        }
        OutlinedButton(
            onClick = onOpenGuide,
            shape = RoundedCornerShape(999.dp),
            border = BorderStroke(1.dp, palette.canvas.copy(alpha = 0.36f)),
            colors =
                ButtonDefaults.outlinedButtonColors(
                    containerColor = palette.canvas.copy(alpha = 0.14f),
                    contentColor = palette.canvas,
                ),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            modifier = Modifier.heightIn(min = 48.dp).testTag("gesture-coach-guide-button"),
        ) {
            Text(
                text = stringResource(R.string.gesture_tooltip_all_gestures),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            )
        }
        Spacer(Modifier.weight(1f, fill = false))
    }
}

/**
 * Large, high-contrast, non-interactive pointer-caret tooltip floating above the composer pointing
 * upward toward the revealed message during the user's first 3 long-press reveals. Deliberately
 * installs zero pointer handlers so it NEVER interrupts the active hold-to-peek gesture.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LongPressDisambiguationTooltip(
    coach: GestureDiscoveryCoach,
    gestures: FullMessageGestures,
    nativeLanguageCode: String,
    modifier: Modifier = Modifier,
) {
    val visible = coach.shouldShowLongPressDisambiguation(gestures.meaning)
    val motionEnabled = rememberVipiMotionEnabled()
    val palette = vipiPalette()
    val density = LocalDensity.current
    val nativeLanguageName = resolveNativeLanguageLabel(nativeLanguageCode)
    var measuredWidthPx by remember { mutableFloatStateOf(with(density) { 312.dp.toPx() }) }
    val enterTransition =
        if (motionEnabled) {
            fadeIn(VipiMotion.snappySpec(true)) +
                scaleIn(initialScale = 0.95f, animationSpec = VipiMotion.snappySpec(true)) +
                slideInVertically(animationSpec = VipiMotion.snappyIntOffset(true)) { it / 4 }
        } else fadeIn(VipiMotion.fadeSpec(false))
    val exitTransition = fadeOut(VipiMotion.exitFastSpec(motionEnabled))

    AnimatedVisibility(
        visible = visible,
        enter = enterTransition,
        exit = exitTransition,
        modifier = modifier.clearAndSetSemantics {},
    ) {
        val shape =
            remember(measuredWidthPx) {
                AnchoredPointerTooltipShape(
                    caretEdge = TooltipCaretEdge.TOP,
                    caretOffsetPx = measuredWidthPx / 2f,
                )
            }
        Box(
            modifier =
                Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 12.dp)
                    .widthIn(max = 336.dp)
                    .onSizeChanged { measuredWidthPx = it.width.toFloat() }
                    .shadow(elevation = 12.dp, shape = shape, clip = false)
                    .clip(shape)
                    .background(palette.ink, shape)
                    .border(1.5.dp, palette.action.copy(alpha = 0.9f), shape)
                    .testTag("long-press-disambiguation-tooltip")
        ) {
            Column(
                modifier =
                    Modifier.padding(start = 14.dp, end = 14.dp, top = 22.dp, bottom = 13.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(32.dp).background(palette.canvas, CircleShape),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.TouchApp,
                            contentDescription = null,
                            tint = palette.ink,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Text(
                        text =
                            stringResource(
                                R.string.gesture_disambiguation_headline,
                                nativeLanguageName,
                            ),
                        style =
                            MaterialTheme.typography.titleSmall.copy(
                                fontSize = 15.5.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                        color = palette.canvas,
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    DisambiguationLegendPill(
                        stringResource(R.string.gesture_legend_tap_hear),
                        palette.canvas,
                    )
                    DisambiguationLegendPill(
                        stringResource(R.string.gesture_legend_tap_react),
                        palette.canvas,
                    )
                    DisambiguationLegendPill(
                        stringResource(R.string.gesture_legend_pinch_grammar),
                        palette.canvas,
                    )
                }
            }
        }
    }
}

@Composable
private fun DisambiguationLegendPill(text: String, foreground: androidx.compose.ui.graphics.Color) {
    Text(
        text = text,
        style =
            MaterialTheme.typography.labelMedium.copy(
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
            ),
        color = foreground,
        maxLines = 1,
        modifier =
            Modifier.background(foreground.copy(alpha = 0.16f), RoundedCornerShape(999.dp))
                .padding(horizontal = 10.dp, vertical = 5.dp),
    )
}
