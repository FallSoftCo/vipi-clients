package co.fallsoft.vipi.chat

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.etiquette.EtiquettePayload
import co.fallsoft.vipi.media.MediaMotionSpecs
import co.fallsoft.vipi.media.VoiceRecorderHaptics
import co.fallsoft.vipi.ui.LocalVipiPalette
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.onOutgoing
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun ChatBubbleFrame(
    outgoing: Boolean,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    spotlight: Boolean = false,
    cornerOverlayModifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val palette = vipiPalette()
    val context = if (outgoing) palette.onOutgoing() else palette
    val motionEnabled = rememberVipiMotionEnabled()
    val density = LocalDensity.current
    val shape =
        RoundedCornerShape(
            topStart = 20.dp,
            topEnd = 20.dp,
            bottomStart = if (outgoing) 20.dp else 5.dp,
            bottomEnd = if (outgoing) 5.dp else 20.dp,
        )
    val spotlightScale by
        animateFloatAsState(
            targetValue = if (spotlight) 1.02f else 1f,
            animationSpec = VipiMotion.snappySpec(motionEnabled),
            label = "bubble-spotlight-scale",
        )
    val spotlightElevation by
        animateDpAsState(
            targetValue = if (spotlight) 10.dp else 0.dp,
            animationSpec = VipiMotion.snappyDp(motionEnabled),
            label = "bubble-spotlight-elevation",
        )
    val light = palette.canvas.luminance() > .5f
    val frame =
        modifier
            .widthIn(max = 520.dp)
            .graphicsLayer {
                if (spotlightScale != 1f || spotlightElevation > 0.dp) {
                    scaleX = spotlightScale
                    scaleY = spotlightScale
                    shadowElevation = with(density) { spotlightElevation.toPx() }
                    this.shape = shape
                    clip = false
                }
            }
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
                Box(Modifier.bubbleHighlight(highlighted, shape).then(cornerOverlayModifier)) {
                    content()
                }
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
            val xShift = if (outgoing) 6.dp.roundToPx() else (-6).dp.roundToPx()
            val yShift = -(placeable.height - 2.dp.roundToPx())
            placeable.placeRelative(xShift, yShift)
        }
    }

/**
 * Positions the resting reaction hint chip cleanly outside the top-outer bubble shoulder with zero
 * layout footprint so it never inflates short bubbles, clips text, or overlaps borders.
 */
internal fun Modifier.topOuterReactionHint(outgoing: Boolean): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
        layout(0, 0) {
            val gapPx = REACTION_HINT_OUTER_GAP.roundToPx()
            val chipDiameterPx = REACTION_HINT_CHIP_DIAMETER.roundToPx()
            val touchInsetPx = ((placeable.width - chipDiameterPx) / 2).coerceAtLeast(0)
            val xShift =
                if (outgoing) -(gapPx + chipDiameterPx + touchInsetPx) else (gapPx - touchInsetPx)
            val yShift = REACTION_HINT_CENTER_Y_FROM_TOP.roundToPx() - placeable.height / 2
            placeable.placeRelative(xShift, yShift)
        }
    }

/**
 * The conversation row contract: hug the message, cap long text, and reserve the same reachable
 * trailing space for taps and replies.
 */
internal data class MessageRowFlags(
    val highlighted: Boolean = false,
    val spotlight: Boolean = false,
)

@Composable
internal fun ConversationMessageRow(
    outgoing: Boolean,
    modifier: Modifier = Modifier,
    bubbleModifier: Modifier = Modifier,
    bubblePinchModifier: Modifier = Modifier,
    flags: MessageRowFlags = MessageRowFlags(),
    cornerOverlayModifier: Modifier = Modifier,
    topPadding: Dp = 12.dp,
    topOuterBadge: (@Composable () -> Unit)? = null,
    topOuterHint: (@Composable () -> Unit)? = null,
    sideErrorIndicator: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val highlighted = flags.highlighted
    val spotlight = flags.spotlight
    Row(
        Modifier.fillMaxWidth().then(modifier),
        horizontalArrangement = if (outgoing) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom,
    ) {
        if (outgoing) Spacer(Modifier.width(if (sideErrorIndicator != null) 8.dp else 44.dp))
        if (outgoing && sideErrorIndicator != null) {
            Box(Modifier.padding(end = 4.dp, bottom = 2.dp)) { sideErrorIndicator() }
        }
        Box(Modifier.weight(1f, fill = false).widthIn(max = 520.dp).padding(top = topPadding)) {
            Box(bubbleModifier) {
                Box(bubblePinchModifier) {
                    ChatBubbleFrame(
                        outgoing,
                        highlighted = highlighted,
                        spotlight = spotlight,
                        cornerOverlayModifier = cornerOverlayModifier,
                    ) {
                        content()
                    }
                }
                if (topOuterBadge != null) {
                    Box(
                        Modifier.align(if (outgoing) Alignment.TopStart else Alignment.TopEnd)
                            .topOuterReactionBadge(outgoing)
                    ) {
                        topOuterBadge()
                    }
                }
                if (topOuterHint != null) {
                    Box(
                        Modifier.align(if (outgoing) Alignment.TopStart else Alignment.TopEnd)
                            .topOuterReactionHint(outgoing)
                    ) {
                        topOuterHint()
                    }
                }
            }
        }
        if (!outgoing) Spacer(Modifier.width(44.dp))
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
internal fun ChatMessageMetadata(
    item: ChatItem,
    locale: Locale,
    saved: Boolean = false,
    onRetry: (() -> Unit)? = null,
) {
    ChatMessageMetadata(
        item.state,
        item.createdAt,
        item.outgoing,
        locale,
        "message-meta-${item.id}",
        silent = item.silent,
        saved = saved,
        onRetry = onRetry,
        etiquette = item.features.etiquette,
    )
}

internal fun shouldShowMessageStatusText(
    state: String,
    outgoing: Boolean,
    error: Boolean,
): Boolean =
    error ||
        state == "imported" ||
        (outgoing && state !in setOf("queued", "pending", "accepted", "delivered", "read"))

internal fun shouldRenderInlineBubbleErrorText(
    state: String,
    hasSideErrorIndicator: Boolean,
): Boolean = !hasSideErrorIndicator && state in setOf("failed", "expired", "cancelled")

/**
 * Calm circular status affordance placed beside (never jammed inside) an outgoing message bubble
 * when delivery permanently failed or expired, supporting one-tap retry.
 */
@Composable
internal fun FailedSendStatusIndicator(
    state: String,
    identifier: String,
    onRetry: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    if (state !in setOf("failed", "expired", "cancelled")) return
    val palette = vipiPalette()
    val retryable = onRetry != null
    val statusLabel = deliveryLabel(state, outgoing = true)
    val actionLabel =
        if (retryable) "$statusLabel. ${stringResource(R.string.chat_tap_to_retry)}"
        else statusLabel
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .size(48.dp)
                .then(
                    if (retryable) {
                        Modifier.semantics {
                                role = Role.Button
                                contentDescription = actionLabel
                            }
                            .clickable(onClick = onRetry!!)
                            .testTag("$identifier-retry")
                    } else {
                        Modifier.semantics { contentDescription = actionLabel }
                            .testTag("$identifier-status-error")
                    }
                ),
    ) {
        Surface(
            shape = androidx.compose.foundation.shape.CircleShape,
            color = palette.failed.copy(alpha = 0.14f),
            modifier = Modifier.size(26.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector =
                        if (retryable) Icons.Outlined.Refresh else Icons.Outlined.ErrorOutline,
                    contentDescription = null,
                    tint = palette.failed,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}

@Composable
internal fun ChatMessageMetadata(
    item: ChatItem,
    locale: Locale,
    saved: Boolean = false,
    hasSideErrorIndicator: Boolean = false,
    onRetry: (() -> Unit)? = null,
) {
    ChatMessageMetadata(
        item.state,
        item.createdAt,
        item.outgoing,
        locale,
        "message-meta-${item.id}",
        silent = item.silent,
        saved = saved,
        onRetry = onRetry,
        etiquette = item.features.etiquette,
        hasSideErrorIndicator = hasSideErrorIndicator,
    )
}

@Composable
internal fun ChatMessageMetadata(
    state: String,
    createdAt: Long,
    outgoing: Boolean,
    locale: Locale,
    identifier: String,
    silent: Boolean = false,
    saved: Boolean = false,
    onRetry: (() -> Unit)? = null,
    etiquette: EtiquettePayload? = null,
    hasSideErrorIndicator: Boolean = false,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val is24Hour = android.text.format.DateFormat.is24HourFormat(context)
    val etiquetteCaption =
        etiquetteMicroStatusLabel(etiquette, outgoing, locale, is24Hour, context.resources)
    val status = deliveryLabel(state, outgoing)
    val time = DateFormat.getTimeInstance(DateFormat.SHORT, locale).format(Date(createdAt))
    val error = state in setOf("failed", "expired", "cancelled")
    val showInlineError = shouldRenderInlineBubbleErrorText(state, hasSideErrorIndicator)
    val retryAction = if (outgoing && state == "failed" && !hasSideErrorIndicator) onRetry else null
    val retryable = retryAction != null
    val palette = vipiPalette()
    val ink = if (error && !hasSideErrorIndicator) palette.failed else palette.secondary
    Row(
        Modifier.testTag(identifier)
            .then(
                if (retryAction != null) {
                    Modifier.clickable(onClick = retryAction)
                } else {
                    Modifier.clearAndSetSemantics {}
                }
            ),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (retryable) {
            Text(
                stringResource(R.string.chat_tap_to_retry),
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = palette.failed,
                modifier = Modifier.testTag("$identifier-retry"),
            )
            Spacer(Modifier.width(8.dp))
        } else if (
            shouldShowMessageStatusText(state, outgoing, error) && (!error || showInlineError)
        ) {
            Text(status, fontSize = 12.sp, lineHeight = 16.sp, color = ink)
            Spacer(Modifier.width(8.dp))
        }
        if (saved) {
            Icon(
                Icons.Outlined.Bookmark,
                contentDescription = null,
                modifier = Modifier.size(13.dp),
                tint = palette.action,
            )
            Spacer(Modifier.width(4.dp))
        }
        if (etiquetteCaption != null) {
            Text(
                etiquetteCaption,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                color = ink,
                modifier = Modifier.testTag("$identifier-etiquette"),
            )
            Spacer(Modifier.width(6.dp))
        }
        if (silent) {
            Icon(
                Icons.Outlined.NotificationsOff,
                contentDescription = null,
                modifier = Modifier.size(13.dp).testTag("$identifier-silent"),
                tint = ink,
            )
            Spacer(Modifier.width(4.dp))
        }
        Text(time, fontSize = 12.sp, lineHeight = 16.sp, color = ink)
        if (outgoing && !hasSideErrorIndicator) {
            Spacer(Modifier.width(4.dp))
            ChatDeliveryIcon(state, null)
        } else if (outgoing && !error) {
            Spacer(Modifier.width(4.dp))
            ChatDeliveryIcon(state, null)
        }
    }
}

@Composable
internal fun ChatDeliveryIcon(state: String, description: String?) {
    val palette = vipiPalette()
    val motionEnabled = rememberVipiMotionEnabled()
    val ink =
        if (state in setOf("failed", "expired", "cancelled")) palette.failed else palette.secondary
    val targetTint = if (state != "read") ink else palette.read
    val tint by
        animateColorAsState(
            targetValue = targetTint,
            animationSpec = VipiMotion.inkCrossfadeSpec(motionEnabled),
            label = "delivery-icon-tint",
        )
    val iconKey =
        when (state) {
            "accepted" -> "accepted"
            "delivered",
            "read" -> "double_check"
            "queued",
            "pending" -> "pending"
            "failed",
            "expired",
            "cancelled" -> "error"
            else -> "unknown"
        }
    AnimatedContent(
        targetState = iconKey,
        transitionSpec = {
            if (!motionEnabled) {
                    fadeIn(VipiMotion.ReducedFade) togetherWith fadeOut(VipiMotion.ReducedFade)
                } else {
                    (scaleIn(VipiMotion.bouncyMicroSpec(true), initialScale = 0.72f) +
                            fadeIn(VipiMotion.InkCrossfade))
                        .togetherWith(
                            scaleOut(VipiMotion.exitFastSpec(true), targetScale = 0.72f) +
                                fadeOut(VipiMotion.InkCrossfade)
                        )
                }
                .using(SizeTransform(clip = false))
        },
        label = "delivery-icon",
    ) { key ->
        val icon =
            when (key) {
                "accepted" -> Icons.Outlined.Done
                "double_check" -> Icons.Outlined.DoneAll
                "pending" -> Icons.Outlined.Schedule
                "error" -> Icons.Outlined.ErrorOutline
                else -> Icons.Outlined.HelpOutline
            }
        Icon(icon, description, modifier = Modifier.size(16.dp), tint = tint)
    }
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

internal object ContactAvatarCache {
    private val cache =
        object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount.coerceAtLeast(1)
        }

    fun get(userID: String, peer: java.util.UUID, revision: Int): Bitmap? =
        cache.get("$userID/$peer/$revision")?.takeIf { !it.isRecycled }

    fun put(userID: String, peer: java.util.UUID, revision: Int, bitmap: Bitmap) {
        if (!bitmap.isRecycled) cache.put("$userID/$peer/$revision", bitmap)
    }

    fun clear() = cache.evictAll()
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
    val avatarRev = avatars?.revision ?: 0
    val cachedBitmap =
        remember(avatars, avatarRev, peer) {
            avatars?.let { ContactAvatarCache.get(it.userID, peer, avatarRev) }
        }
    var bitmap by remember(avatars, peer) { mutableStateOf(cachedBitmap) }
    LaunchedEffect(avatars, avatarRev, peer) {
        if (avatars == null) {
            bitmap = null
            return@LaunchedEffect
        }
        val hit = ContactAvatarCache.get(avatars.userID, peer, avatarRev)
        if (hit != null) {
            bitmap = hit
            return@LaunchedEffect
        }
        val decoded =
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                suspendRunCatching {
                    avatars.avatar(peer)?.jpeg?.let {
                        BitmapFactory.decodeByteArray(it, 0, it.size)
                    }
                }
                    .getOrNull()
            }
        if (decoded != null) {
            ContactAvatarCache.put(avatars.userID, peer, avatarRev, decoded)
        }
        bitmap = decoded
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
            val resolvedBitmap = bitmap
            if (resolvedBitmap != null)
                androidx.compose.foundation.Image(
                    resolvedBitmap.asImageBitmap(),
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

internal fun vipiMediaMotionSpecs(motionEnabled: Boolean): MediaMotionSpecs =
    MediaMotionSpecs(
        snappyFloat = VipiMotion.snappySpec(motionEnabled),
        smoothFloat = VipiMotion.smoothSpec(motionEnabled),
        smoothOffset = VipiMotion.smoothSpec(motionEnabled, Offset.VisibilityThreshold),
        gentleFloat = VipiMotion.gentleSpec(motionEnabled),
        exitFastFloat = VipiMotion.exitFastSpec(motionEnabled),
        inkCrossfadeFloat = VipiMotion.inkCrossfadeSpec(motionEnabled),
        reducedFadeFloat = VipiMotion.ReducedFade,
        inkCrossfadeColor = VipiMotion.inkCrossfadeSpec(motionEnabled),
        reducedFadeColor = VipiMotion.fadeSpec(false),
    )

internal fun vipiVoiceRecorderHaptics(): VoiceRecorderHaptics =
    VoiceRecorderHaptics(
        onRecordStart = { view -> VipiHaptics.voiceRecordStart(view) },
        onLockSnap = { view -> VipiHaptics.voiceLockSnap(view) },
        onDiscard = { view -> VipiHaptics.voiceDiscard(view) },
    )
