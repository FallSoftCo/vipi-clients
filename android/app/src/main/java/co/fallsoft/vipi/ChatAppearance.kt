package co.fallsoft.vipi

import android.animation.ValueAnimator
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/**
 * The decorative canvas has no hit targets; the complete scroll/gesture viewport remains intact.
 */
@Composable
internal fun ChatCanvas(modifier: Modifier = Modifier) {
    val ink = MaterialTheme.colorScheme.onBackground.copy(alpha = .045f)
    Canvas(modifier) {
        val step = 32.dp.toPx()
        var y = step / 2
        var row = 0
        while (y < size.height) {
            var x = if (row % 2 == 0) step / 2 else step
            while (x < size.width) {
                drawCircle(ink, .8.dp.toPx(), Offset(x, y))
                x += step
            }
            row++
            y += step
        }
    }
}

@Composable
internal fun ChatBubbleFrame(
    outgoing: Boolean,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    content: @Composable () -> Unit,
) {
    val palette = vipiPalette()
    val context = if (outgoing) palette.onOutgoing() else palette
    val shape =
        RoundedCornerShape(
            topStart = 20.dp,
            topEnd = 20.dp,
            bottomStart = if (outgoing) 20.dp else 5.dp,
            bottomEnd = if (outgoing) 5.dp else 20.dp,
        )
    val light = palette.canvas.luminance() > .5f
    val frame =
        modifier
            .widthIn(max = 520.dp)
            .then(
                if (light)
                    Modifier.dropShadow(
                        shape,
                        Shadow(
                            radius = 2.dp,
                            spread = 0.dp,
                            color = palette.bubbleShadow,
                            offset = DpOffset(0.dp, 1.dp),
                        ),
                    )
                else Modifier
            )
    Surface(
        modifier = frame,
        shape = shape,
        color = if (outgoing) palette.outgoing else palette.incoming,
        contentColor = context.ink,
        shadowElevation = if (light) 0.dp else 1.dp,
        border =
            BorderStroke(
                if (light) 1.dp else .5.dp,
                if (outgoing) palette.outgoingOutline else palette.incomingOutline,
            ),
    ) {
        CompositionLocalProvider(LocalVipiPalette provides context) {
            MaterialTheme(
                colorScheme =
                    MaterialTheme.colorScheme.copy(
                        onSurface = context.ink,
                        onSurfaceVariant = context.secondary,
                        primary = context.action,
                        onPrimary = context.onAction,
                        error = context.failed,
                    )
            ) {
                Box(Modifier.bubbleHighlight(highlighted, shape)) { content() }
            }
        }
    }
}

@Composable
internal fun Modifier.bubbleHighlight(highlighted: Boolean, shape: Shape): Modifier {
    val animate = ValueAnimator.areAnimatorsEnabled()
    val alpha by
        animateFloatAsState(
            targetValue = if (highlighted) 1f else 0f,
            animationSpec = if (animate) tween(250) else snap(),
            label = "BubbleQuoteHighlight",
        )
    if (alpha <= 0f) return this
    val tint = vipiPalette().action
    return this.background(tint.copy(alpha = 0.12f * alpha), shape)
        .border(1.5.dp, tint.copy(alpha = 0.42f * alpha), shape)
}

/**
 * Docks an applied reaction pill along the top-outer bubble shoulder without invading text padding.
 */
internal fun Modifier.topOuterReactionBadge(outgoing: Boolean): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) {
            val xShift = if (outgoing) 8.dp.roundToPx() else (-8).dp.roundToPx()
            val yShift = -(placeable.height - 4.dp.roundToPx())
            placeable.placeRelative(xShift, yShift)
        }
    }

/**
 * The conversation row contract: hug the message, cap long text, and reserve the same reachable
 * trailing space for taps and replies.
 */
@Composable
internal fun ConversationMessageRow(
    outgoing: Boolean,
    modifier: Modifier = Modifier,
    bubbleModifier: Modifier = Modifier,
    highlighted: Boolean = false,
    topOuterBadge: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().then(modifier),
        horizontalArrangement = if (outgoing) Arrangement.End else Arrangement.Start,
    ) {
        if (outgoing) Spacer(Modifier.width(32.dp))
        Box(Modifier.weight(1f, fill = false).widthIn(max = 520.dp).padding(top = 12.dp)) {
            Box(bubbleModifier) {
                ChatBubbleFrame(outgoing, highlighted = highlighted) { content() }
                if (topOuterBadge != null) {
                    Box(
                        Modifier.align(if (outgoing) Alignment.TopStart else Alignment.TopEnd)
                            .topOuterReactionBadge(outgoing)
                    ) {
                        topOuterBadge()
                    }
                }
            }
        }
        if (!outgoing) Spacer(Modifier.width(32.dp))
    }
}

@Composable
internal fun BubbleFooterColumn(
    modifier: Modifier = Modifier,
    quote: (@Composable () -> Unit)? = null,
    body: @Composable () -> Unit,
    footer: @Composable () -> Unit,
) {
    androidx.compose.ui.layout.Layout(
        content = {
            if (quote != null) quote()
            Column { body() }
            Box { footer() }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0)
        var cursor = 0
        val quoteMeasurable = if (quote != null) measurables[cursor++] else null
        val bodyPlaceable = measurables[cursor++].measure(loose)
        val footerPlaceable = measurables[cursor].measure(loose)
        val quoteDesired =
            quoteMeasurable
                ?.maxIntrinsicWidth(constraints.maxHeight)
                ?.coerceAtMost(constraints.maxWidth) ?: 0
        val width =
            maxOf(quoteDesired, bodyPlaceable.width, footerPlaceable.width)
                .coerceIn(constraints.minWidth, constraints.maxWidth)
        val quotePlaceable =
            quoteMeasurable?.measure(constraints.copy(minWidth = width, maxWidth = width))
        val quoteHeight = quotePlaceable?.height ?: 0
        val height = quoteHeight + bodyPlaceable.height + footerPlaceable.height
        layout(width, height) {
            quotePlaceable?.placeRelative(0, 0)
            bodyPlaceable.placeRelative(0, quoteHeight)
            footerPlaceable.placeRelative(
                (width - footerPlaceable.width).coerceAtLeast(0),
                quoteHeight + bodyPlaceable.height,
            )
        }
    }
}

/** A check is never a read assertion. Only the explicit remote 'read' state gets read tint. */
@Composable
internal fun ChatMessageMetadata(item: ChatItem, locale: Locale) {
    ChatMessageMetadata(
        item.state,
        item.createdAt,
        item.outgoing,
        locale,
        "message-meta-${item.id}",
    )
}

@Composable
internal fun ChatMessageMetadata(
    state: String,
    createdAt: Long,
    outgoing: Boolean,
    locale: Locale,
    identifier: String,
) {
    val status = deliveryLabel(state, outgoing)
    val time = DateFormat.getTimeInstance(DateFormat.SHORT, locale).format(Date(createdAt))
    val error = state in setOf("failed", "expired", "cancelled")
    val palette = vipiPalette()
    val ink = if (error) palette.failed else palette.secondary
    Row(
        Modifier.testTag(identifier).clearAndSetSemantics {},
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Nonroutine failures/imports/unknowns keep a readable explanation, never an unexplained
        // glyph.
        if (
            error ||
                state == "imported" ||
                state !in setOf("queued", "pending", "accepted", "delivered", "read")
        ) {
            Text(status, fontSize = 12.sp, lineHeight = 16.sp, color = ink)
            Spacer(Modifier.width(8.dp))
        }
        Text(time, fontSize = 12.sp, lineHeight = 16.sp, color = ink)
        if (outgoing) {
            Spacer(Modifier.width(4.dp))
            ChatDeliveryIcon(state, null)
        }
    }
}

@Composable
internal fun ChatDeliveryIcon(state: String, description: String?) {
    val palette = vipiPalette()
    val ink =
        if (state in setOf("failed", "expired", "cancelled")) palette.failed else palette.secondary
    val icon =
        when (state) {
            "accepted" -> Icons.Outlined.Done
            "delivered",
            "read" -> Icons.Outlined.DoneAll
            "queued",
            "pending" -> Icons.Outlined.Schedule
            "failed",
            "expired",
            "cancelled" -> Icons.Outlined.ErrorOutline
            else -> Icons.Outlined.HelpOutline
        }
    val tint = if (state != "read") ink else palette.read
    Icon(icon, description, modifier = Modifier.size(16.dp), tint = tint)
}

/** Initials are derived from actual contact text, never fetched/invented photos. */
internal fun contactInitials(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    fun first(value: String): String {
        val iterator = android.icu.text.BreakIterator.getCharacterInstance(Locale.ROOT)
        iterator.setText(value)
        iterator.first()
        val end = iterator.next()
        return if (end == android.icu.text.BreakIterator.DONE) "" else value.substring(0, end)
    }
    return when (words.size) {
        0 -> ""
        1 -> first(words.first())
        else -> first(words.first()) + first(words.last())
    }.uppercase(Locale.ROOT)
}

@Composable
internal fun ContactAvatar(
    name: String,
    peer: java.util.UUID,
    diameter: androidx.compose.ui.unit.Dp = 34.dp,
) {
    // This is a decorative identity icon; the adjacent real name scales with
    // text settings. Keep its glyph inside the fixed circle at every font size.
    val avatars = LocalAvatarChat.current
    val bitmap =
        androidx.compose.runtime.remember(avatars, avatars?.revision, peer) {
            avatars?.avatar(peer)?.jpeg?.let {
                android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size)
            }
        }
    val glyphSize = with(LocalDensity.current) { (diameter.toPx() * .42f).toSp() }
    val palette = vipiPalette()
    val slot = ((peer.mostSignificantBits xor peer.leastSignificantBits) and 3).toInt()
    Surface(
        color = palette.avatars[slot],
        shape = androidx.compose.foundation.shape.CircleShape,
        modifier = Modifier.size(diameter).clearAndSetSemantics {},
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (bitmap != null)
                androidx.compose.foundation.Image(
                    bitmap.asImageBitmap(),
                    null,
                    Modifier.size(diameter),
                )
            else
                Text(
                    contactInitials(name),
                    fontSize = glyphSize,
                    lineHeight = glyphSize * 1.15f,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.avatarInk,
                    maxLines = 1,
                )
        }
    }
}
