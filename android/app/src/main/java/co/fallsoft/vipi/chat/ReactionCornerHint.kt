package co.fallsoft.vipi.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette
import java.util.UUID

internal object ReactionCornerHintStore {
    const val SCOPE = "local"
    const val KEY = "reaction-corner-opens"
    const val RETIREMENT_OPENS = 3

    fun openCount(vault: VaultStore?): Int {
        if (vault == null) return 0
        return runCatching {
                vault.transaction {
                    vault
                        .get(SCOPE, KEY)
                        ?.toString(Charsets.UTF_8)
                        ?.trim()
                        ?.toIntOrNull()
                        ?.coerceAtLeast(0) ?: 0
                }
            }
            .getOrDefault(0)
    }

    fun shouldShowRestingCue(vault: VaultStore?): Boolean = openCount(vault) < RETIREMENT_OPENS

    fun recordOpen(vault: VaultStore?): Int {
        if (vault == null) return 0
        return runCatching {
                vault.transaction {
                    val current =
                        vault
                            .get(SCOPE, KEY)
                            ?.toString(Charsets.UTF_8)
                            ?.trim()
                            ?.toIntOrNull()
                            ?.coerceAtLeast(0) ?: 0
                    val next = current + 1
                    vault.put(SCOPE, KEY, next.toString().toByteArray(Charsets.UTF_8))
                    next
                }
            }
            .getOrDefault(0)
    }
}

internal fun latestReactionCornerHintMessageId(
    messages: List<ChatItem>,
    isMessageRequest: Boolean,
    blocked: Boolean,
    needsRecovery: Boolean,
    hasReactions: (ChatItem) -> Boolean,
): UUID? {
    if (isMessageRequest || blocked || needsRecovery) return null
    return messages
        .lastOrNull {
            it.state in setOf("accepted", "delivered", "read") &&
                it.features.reaction == null &&
                !hasReactions(it)
        }
        ?.id
}

internal fun latestGroupReactionCornerHintMessageId(
    messages: List<GroupMessage>,
    blockedPeers: Set<UUID>,
    hasReactions: (GroupMessage) -> Boolean,
): UUID? =
    messages
        .lastOrNull {
            it.sender !in blockedPeers &&
                it.delivery in setOf(GroupDelivery.ACCEPTED, GroupDelivery.RECEIVED) &&
                it.features.reaction == null &&
                !hasReactions(it)
        }
        ?.id

/**
 * Draws a whisper-quiet (~26% secondary ink) Day-1 top-outer corner affordance and an immediate
 * localized hold-arm glow without changing bubble layout or bounds by even 1px.
 */
@Composable
internal fun Modifier.reactionCornerAffordance(
    outgoing: Boolean,
    showRestingCue: Boolean,
    arming: Boolean,
    cornerRadius: Dp = 20.dp,
    restingTint: Color = vipiPalette().secondary,
    armingGlowColor: Color = vipiPalette().action,
): Modifier {
    val motionEnabled = rememberVipiMotionEnabled()
    val restingAlpha by
        animateFloatAsState(
            targetValue = if (showRestingCue && !arming) 1f else 0f,
            animationSpec =
                if (!showRestingCue) {
                    if (motionEnabled) VipiMotion.exitFastSpec(true) else VipiMotion.ReducedFade
                } else {
                    VipiMotion.inkCrossfadeSpec(motionEnabled)
                },
            label = "reaction-corner-resting-alpha",
        )
    val armProgress by
        animateFloatAsState(
            targetValue = if (arming) 1f else 0f,
            animationSpec = VipiMotion.snappySpec(motionEnabled),
            label = "reaction-corner-arm-glow",
        )
    if (restingAlpha <= 0.005f && armProgress <= 0.005f) return this
    return this.drawWithContent {
        drawContent()
        val outerOnRight = if (layoutDirection == LayoutDirection.Rtl) outgoing else !outgoing
        val cornerPx = cornerRadius.toPx().coerceAtMost(minOf(size.width, size.height) / 2f)
        val anchorX = if (outerOnRight) size.width else 0f

        if (armProgress > 0.005f && size.width > 0f && size.height > 0f) {
            val bubblePath =
                Path().apply {
                    addRoundRect(
                        RoundRect(
                            left = 0f,
                            top = 0f,
                            right = size.width,
                            bottom = size.height,
                            topLeftCornerRadius = CornerRadius(cornerPx, cornerPx),
                            topRightCornerRadius = CornerRadius(cornerPx, cornerPx),
                            bottomLeftCornerRadius = CornerRadius(0f, 0f),
                            bottomRightCornerRadius = CornerRadius(0f, 0f),
                        )
                    )
                }
            clipPath(bubblePath) {
                val glowCenter = Offset(anchorX, 0f)
                val glowRadius = 38.dp.toPx() * (0.85f + 0.15f * armProgress)
                drawCircle(
                    brush =
                        Brush.radialGradient(
                            colors =
                                listOf(
                                    armingGlowColor.copy(alpha = 0.24f * armProgress),
                                    armingGlowColor.copy(alpha = 0.08f * armProgress),
                                    Color.Transparent,
                                ),
                            center = glowCenter,
                            radius = glowRadius,
                        ),
                    radius = glowRadius,
                    center = glowCenter,
                )
            }
            val arcInset = 3.5.dp.toPx()
            val arcDiameter = ((cornerPx - arcInset) * 2f).coerceAtLeast(10.dp.toPx())
            val arcLeft = if (outerOnRight) size.width - arcInset - arcDiameter else arcInset
            drawArc(
                color = armingGlowColor.copy(alpha = 0.62f * armProgress),
                startAngle = if (outerOnRight) -76f else 194f,
                sweepAngle = 62f,
                useCenter = false,
                topLeft = Offset(arcLeft, arcInset),
                size = Size(arcDiameter, arcDiameter),
                style = Stroke(width = 1.75.dp.toPx(), cap = StrokeCap.Round),
            )
            drawPlusMicroMark(
                outerOnRight = outerOnRight,
                color = armingGlowColor.copy(alpha = 0.82f * armProgress),
                strokePx = 1.35.dp.toPx(),
                armSpanPx = 2.2.dp.toPx(),
            )
        }

        if (restingAlpha > 0.005f && size.width > 0f && size.height > 0f) {
            val badgeRadius = 6.5.dp.toPx()
            val badgeCenter =
                Offset(
                    x = if (outerOnRight) size.width - 10.dp.toPx() else 10.dp.toPx(),
                    y = 10.dp.toPx(),
                )
            drawCircle(
                color = restingTint.copy(alpha = 0.10f * restingAlpha),
                radius = badgeRadius,
                center = badgeCenter,
            )
            drawCircle(
                color = restingTint.copy(alpha = 0.24f * restingAlpha),
                radius = badgeRadius,
                center = badgeCenter,
                style = Stroke(width = 1.dp.toPx()),
            )
            val plusColor = restingTint.copy(alpha = 0.56f * restingAlpha)
            val arm = 2.6.dp.toPx()
            val strokePx = 1.25.dp.toPx()
            drawLine(
                color = plusColor,
                start = Offset(badgeCenter.x - arm, badgeCenter.y),
                end = Offset(badgeCenter.x + arm, badgeCenter.y),
                strokeWidth = strokePx,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = plusColor,
                start = Offset(badgeCenter.x, badgeCenter.y - arm),
                end = Offset(badgeCenter.x, badgeCenter.y + arm),
                strokeWidth = strokePx,
                cap = StrokeCap.Round,
            )
        }
    }
}

/**
 * Renders the resting `+` reaction discovery mark on the outer bubble shoulder (outside `Surface`
 * clip) so it never overlaps message text, timestamps, reaction counts, or bubble tails on compact
 * widths or RTL layouts.
 */
@Composable
internal fun RestingReactionPlusBadge(
    visible: Boolean,
    restingTint: Color = vipiPalette().secondary,
) {
    val motionEnabled = rememberVipiMotionEnabled()
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(VipiMotion.inkCrossfadeSpec(motionEnabled)),
        exit =
            fadeOut(if (motionEnabled) VipiMotion.exitFastSpec(true) else VipiMotion.ReducedFade),
    ) {
        val surfaceFill = vipiPalette().surface
        Canvas(Modifier.size(16.dp)) {
            val radius = 6.5.dp.toPx()
            val center = Offset(size.width / 2f, size.height / 2f)
            drawCircle(color = surfaceFill.copy(alpha = 0.94f), radius = radius, center = center)
            drawCircle(
                color = restingTint.copy(alpha = 0.28f),
                radius = radius,
                center = center,
                style = Stroke(width = 1.dp.toPx()),
            )
            val plusColor = restingTint.copy(alpha = 0.68f)
            val arm = 2.6.dp.toPx()
            val strokePx = 1.25.dp.toPx()
            drawLine(
                color = plusColor,
                start = Offset(center.x - arm, center.y),
                end = Offset(center.x + arm, center.y),
                strokeWidth = strokePx,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = plusColor,
                start = Offset(center.x, center.y - arm),
                end = Offset(center.x, center.y + arm),
                strokeWidth = strokePx,
                cap = StrokeCap.Round,
            )
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPlusMicroMark(
    outerOnRight: Boolean,
    color: Color,
    strokePx: Float,
    armSpanPx: Float,
) {
    val cx = if (outerOnRight) size.width - 8.5.dp.toPx() else 8.5.dp.toPx()
    val cy = 7.5.dp.toPx()
    drawLine(
        color = color,
        start = Offset(cx - armSpanPx, cy),
        end = Offset(cx + armSpanPx, cy),
        strokeWidth = strokePx,
        cap = StrokeCap.Round,
    )
    drawLine(
        color = color,
        start = Offset(cx, cy - armSpanPx),
        end = Offset(cx, cy + armSpanPx),
        strokeWidth = strokePx,
        cap = StrokeCap.Round,
    )
}
