package co.fallsoft.vipi.chat

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import java.text.NumberFormat
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Toggles a reaction emoji off when re-picking the user's current emoji (variation-selector safe).
 */
internal fun toggleReactionSelection(currentEmoji: String?, pickedEmoji: String?): String? =
    pickedEmoji?.takeUnless {
        currentEmoji != null && normalizeReactionEmoji(currentEmoji) == normalizeReactionEmoji(it)
    }

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AppliedReactionsBadge(
    reactions: Map<UUID, String>,
    author: (UUID) -> String,
    onOpenBar: () -> Unit,
    modifier: Modifier = Modifier,
    motionEnabled: Boolean = rememberVipiMotionEnabled(),
) {
    val view = LocalView.current
    var detail by remember { mutableStateOf(false) }
    var latestNonEmpty by remember { mutableStateOf(reactions) }
    if (reactions.isNotEmpty()) latestNonEmpty = reactions
    val shown = if (reactions.isNotEmpty()) reactions else latestNonEmpty
    val label = stringResource(R.string.message_reactions)
    val glyphCounts =
        remember(shown) {
            val counts = linkedMapOf<String, Pair<String, Int>>()
            shown.values.forEach { raw ->
                val norm = normalizeReactionEmoji(raw)
                val existing = counts[norm]
                if (existing == null) counts[norm] = raw to 1
                else counts[norm] = existing.first to (existing.second + 1)
            }
            counts.values.take(3)
        }
    val count = NumberFormat.getIntegerInstance().format(shown.size)
    AnimatedVisibility(
        visible = reactions.isNotEmpty(),
        enter =
            scaleIn(VipiMotion.bouncyMicroSpec(motionEnabled), initialScale = 0.6f) +
                fadeIn(VipiMotion.fadeSpec(motionEnabled)),
        exit =
            scaleOut(VipiMotion.exitFastSpec(motionEnabled), targetScale = 0.6f) +
                fadeOut(VipiMotion.fadeSpec(motionEnabled)),
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
            shadowElevation = 2.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = .35f)),
            modifier =
                modifier
                    .semantics(mergeDescendants = true) {
                        contentDescription = "$label: $count"
                        role = Role.Button
                    }
                    .combinedClickable(
                        role = Role.Button,
                        onClick = { detail = true },
                        onLongClick = {
                            VipiHaptics.reactionMenuOpen(view)
                            onOpenBar()
                        },
                    ),
        ) {
            Row(
                Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    glyphCounts.forEach { (emoji, glyphCount) ->
                        AnimatedReactionGlyph(
                            emoji = emoji,
                            size = 17.dp,
                            animateTrigger = glyphCount,
                            animateOnMount = false,
                            motionEnabled = motionEnabled,
                        )
                    }
                }
                AnimatedVisibility(
                    visible = shown.size > 1,
                    enter =
                        fadeIn(VipiMotion.fadeSpec(motionEnabled)) +
                            expandHorizontally(VipiMotion.bouncyMicroSpec(motionEnabled)),
                    exit =
                        fadeOut(VipiMotion.fadeSpec(motionEnabled)) +
                            shrinkHorizontally(VipiMotion.exitFastSpec(motionEnabled)),
                ) {
                    AnimatedContent(
                        targetState = shown.size,
                        transitionSpec = {
                            if (!motionEnabled) {
                                    fadeIn(VipiMotion.ReducedFade) togetherWith
                                        fadeOut(VipiMotion.ReducedFade)
                                } else {
                                    val up = targetState > initialState
                                    (slideInVertically(VipiMotion.bouncyMicroSpec(true)) { h ->
                                            if (up) h else -h
                                        } + fadeIn(VipiMotion.fadeSpec(true)))
                                        .togetherWith(
                                            slideOutVertically(VipiMotion.exitFastSpec(true)) { h ->
                                                if (up) -h else h
                                            } + fadeOut(VipiMotion.fadeSpec(true))
                                        )
                                }
                                .using(SizeTransform(clip = false))
                        },
                        label = "reaction-count",
                    ) { targetCount ->
                        Text(
                            NumberFormat.getIntegerInstance().format(targetCount),
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        }
    }
    if (detail && reactions.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { detail = false },
            title = { Text(stringResource(R.string.message_reactions)) },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    reactions.entries.forEach { (id, e) ->
                        val reactionLabel = rememberReactionAccessibilityLabel(e)
                        val authorName = author(id)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier =
                                Modifier.padding(vertical = 2.dp).semantics(
                                    mergeDescendants = true
                                ) {
                                    contentDescription = "$authorName: $reactionLabel"
                                },
                        ) {
                            AnimatedReactionGlyph(
                                emoji = e,
                                size = 22.dp,
                                animateTrigger = e,
                                animateOnMount = true,
                                motionEnabled = motionEnabled,
                            )
                            Text(authorName, Modifier.weight(1f))
                            Text(
                                reactionLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton({
                    detail = false
                    onOpenBar()
                }) {
                    Text(stringResource(R.string.message_react_action))
                }
            },
        )
    }
}

@Composable
internal fun ActionFooter(
    id: String,
    outgoing: Boolean,
    open: Boolean,
    openChange: (Boolean) -> Unit,
    actions: TranscriptActions,
    reactions: Map<UUID, String>,
    me: UUID,
    author: (UUID) -> String,
    copyText: String? = null,
    report: (() -> Unit)? = null,
    saved: Boolean = false,
    onToggleSave: (() -> Unit)? = null,
    onRemindMe: (() -> Unit)? = null,
    onPinDecision: (() -> Unit)? = null,
    reply: () -> Unit,
    react: (String?) -> Unit,
    meta: @Composable () -> Unit,
) {
    var picker by remember { mutableStateOf(false) }
    var custom by remember { mutableStateOf("") }
    fun pick(emoji: String?) {
        openChange(false)
        actions.overlay = null
        picker = false
        react(toggleReactionSelection(reactions[me], emoji))
    }
    LaunchedEffect(open, id, reactions, saved) {
        if (open) {
            val bounds = actions.hits[id]?.bounds ?: Rect.Zero
            actions.overlay =
                MessageOverlayRequest(
                    id = id,
                    bounds = bounds,
                    outgoing = outgoing,
                    reactions = reactions,
                    me = me,
                    copyText = copyText,
                    reply = {
                        openChange(false)
                        actions.overlay = null
                        reply()
                    },
                    react = ::pick,
                    openEmojiPicker = {
                        openChange(false)
                        actions.overlay = null
                        picker = true
                    },
                    saved = saved,
                    onToggleSave =
                        onToggleSave?.let { toggle ->
                            {
                                openChange(false)
                                actions.overlay = null
                                toggle()
                            }
                        },
                    onRemindMe =
                        onRemindMe?.let { remind ->
                            {
                                openChange(false)
                                actions.overlay = null
                                remind()
                            }
                        },
                    onPinDecision =
                        onPinDecision?.let { pin ->
                            {
                                openChange(false)
                                actions.overlay = null
                                pin()
                            }
                        },
                    report =
                        report?.let { onReport ->
                            {
                                openChange(false)
                                actions.overlay = null
                                onReport()
                            }
                        },
                    dismiss = {
                        openChange(false)
                        actions.overlay = null
                    },
                )
        } else if (actions.overlay?.id == id) {
            actions.overlay = null
        }
    }
    DisposableEffect(id) {
        onDispose { if (actions.overlay?.id == id) actions.overlay = null }
    }
    val pickerPrompt = picker
    Row(
        Modifier.heightIn(min = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        meta()
    }
    if (pickerPrompt)
        AlertDialog(
            onDismissRequest = { picker = false },
            title = { Text(stringResource(R.string.message_react_action)) },
            text = {
                Column {
                    listOf(listOf("🔥", "😍", "😮", "👏"), listOf("😢", "🙏", "✨", "💯")).forEach {
                        row ->
                        Row {
                            row.forEach { e ->
                                val emojiLabel = rememberReactionAccessibilityLabel(e)
                                TextButton(
                                    onClick = { pick(e) },
                                    modifier =
                                        Modifier.weight(1f).semantics {
                                            contentDescription = emojiLabel
                                            role = Role.Button
                                        },
                                    contentPadding = PaddingValues(0.dp),
                                ) {
                                    AnimatedReactionGlyph(
                                        emoji = e,
                                        size = 30.dp,
                                        animateTrigger = pickerPrompt,
                                        animateOnMount = true,
                                    )
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        custom,
                        { custom = it.take(64) },
                        singleLine = true,
                        label = { Text(stringResource(R.string.message_any_emoji)) },
                    )
                }
            },
            confirmButton = {
                TextButton({ pick(custom) }, enabled = ChatFeatures.validEmoji(custom)) {
                    Text(stringResource(R.string.message_react_action))
                }
            },
        )
}

internal data class OverlayBlurModifiers(
    val backgroundModifier: Modifier,
    val rowModifier: Modifier,
)

@Composable
internal fun rememberOverlayBlurModifiers(
    overlayActive: Boolean,
    motionEnabled: Boolean = rememberVipiMotionEnabled(),
): OverlayBlurModifiers {
    val blurDp by
        animateDpAsState(
            targetValue =
                if (
                    overlayActive && motionEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                )
                    14.dp
                else 0.dp,
            animationSpec = VipiMotion.gentleDp(motionEnabled),
            label = "timeline-overlay-blur",
        )
    return if (blurDp > 0.dp && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        OverlayBlurModifiers(
            backgroundModifier = Modifier.blur(blurDp, BlurredEdgeTreatment.Rectangle),
            rowModifier = Modifier.blur(blurDp, BlurredEdgeTreatment.Unbounded),
        )
    } else {
        OverlayBlurModifiers(Modifier, Modifier)
    }
}

internal fun computeReactionPillOffset(
    bubbleBounds: Rect,
    hostBounds: Rect,
    hostWidthPx: Int,
    hostHeightPx: Int,
    pillWidthPx: Int,
    pillHeightPx: Int,
    outgoing: Boolean,
    marginPx: Int,
    gapPx: Int,
    minTopPx: Int = marginPx,
): IntOffset {
    val bubbleLeft = (bubbleBounds.left - hostBounds.left).roundToInt()
    val bubbleRight = (bubbleBounds.right - hostBounds.left).roundToInt()
    val bubbleTop = (bubbleBounds.top - hostBounds.top).roundToInt()
    val bubbleBottom = (bubbleBounds.bottom - hostBounds.top).roundToInt()
    val rootW = hostWidthPx.coerceAtLeast(1)
    val rootH = hostHeightPx.coerceAtLeast(1)
    val maxX = (rootW - pillWidthPx - marginPx).coerceAtLeast(marginPx)
    val pillX =
        if (outgoing) (bubbleRight - pillWidthPx).coerceIn(marginPx, maxX)
        else bubbleLeft.coerceIn(marginPx, maxX)
    val minY = maxOf(marginPx, minTopPx)
    val maxBottom = (rootH - pillHeightPx - marginPx).coerceAtLeast(minY)
    val desiredAboveY = bubbleTop - pillHeightPx - gapPx
    val fallbackBelowY = (bubbleBottom + gapPx).coerceIn(minY, maxBottom)
    val pillY = if (desiredAboveY >= minY) desiredAboveY else fallbackBelowY
    return IntOffset(pillX, pillY)
}

@Composable
internal fun MessageReactionOverlayHost(gestures: FullMessageGestures) {
    val active = gestures.actions.overlay
    BackHandler(enabled = active != null) { active?.dismiss?.invoke() }
    LaunchedEffect(active?.id) {
        if (active != null) gestures.actions.notifyOverlayOpened()
    }
    val motionEnabled = rememberVipiMotionEnabled()
    val context = LocalContext.current
    val density = LocalDensity.current
    val view = LocalView.current
    var rootBounds by remember { mutableStateOf(Rect.Zero) }
    val visibleState = remember { MutableTransitionState(false) }
    visibleState.targetState = active != null
    var retained by remember { mutableStateOf<MessageOverlayRequest?>(null) }
    if (active != null) retained = active
    LaunchedEffect(visibleState.currentState, visibleState.targetState) {
        if (!visibleState.currentState && !visibleState.targetState) {
            retained = null
        }
    }
    val usesBlur = motionEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val targetScrimAlpha =
        when {
            active == null -> 0f
            usesBlur -> 0.28f
            else -> 0.48f
        }
    val scrimAlpha by
        animateFloatAsState(
            targetValue = targetScrimAlpha,
            animationSpec =
                if (motionEnabled) VipiMotion.gentleSpec(true) else VipiMotion.ReducedFade,
            label = "reaction-overlay-scrim",
        )
    val currentActive = retained
    Box(Modifier.fillMaxSize()) {
        if (scrimAlpha > 0f) {
            Box(
                Modifier.fillMaxSize()
                    .background(Color.Black.copy(alpha = scrimAlpha))
                    .then(
                        if (active != null) {
                            Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = active.dismiss,
                            )
                        } else Modifier
                    )
            )
        }
        Box(
            Modifier.fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .onGloballyPositioned { rootBounds = it.boundsInWindow() }
        ) {
            if (currentActive != null && (visibleState.currentState || visibleState.targetState)) {
                val marginPx = with(density) { 12.dp.roundToPx() }
                val gapPx = with(density) { 8.dp.roundToPx() }
                var pickedEmoji by remember(currentActive.id) { mutableStateOf<String?>(null) }
                AnimatedVisibility(
                    visibleState = visibleState,
                    enter =
                        scaleIn(
                            animationSpec = VipiMotion.snappySpec(motionEnabled),
                            initialScale = 0.88f,
                            transformOrigin =
                                TransformOrigin(if (currentActive.outgoing) 1f else 0f, 1f),
                        ) + fadeIn(VipiMotion.fadeSpec(motionEnabled)),
                    exit =
                        scaleOut(
                            animationSpec = VipiMotion.exitFastSpec(motionEnabled),
                            targetScale = 0.92f,
                            transformOrigin =
                                TransformOrigin(if (currentActive.outgoing) 1f else 0f, 1f),
                        ) + fadeOut(VipiMotion.fadeSpec(motionEnabled)),
                    modifier =
                        Modifier.layout { measurable, constraints ->
                            val placeable =
                                measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                            layout(constraints.maxWidth, constraints.maxHeight) {
                                val hostBounds =
                                    coordinates?.takeIf { it.isAttached }?.boundsInWindow()
                                        ?: rootBounds
                                val viewportTopWindowY = gestures.actions.viewportTopWindowY
                                val minTopPx =
                                    if (viewportTopWindowY > 0f) {
                                        maxOf(
                                            marginPx,
                                            (viewportTopWindowY - hostBounds.top).roundToInt() +
                                                marginPx,
                                        )
                                    } else {
                                        marginPx
                                    }
                                val offset =
                                    computeReactionPillOffset(
                                        bubbleBounds = currentActive.bounds,
                                        hostBounds = hostBounds,
                                        hostWidthPx = constraints.maxWidth,
                                        hostHeightPx = constraints.maxHeight,
                                        pillWidthPx = placeable.width,
                                        pillHeightPx = placeable.height,
                                        outgoing = currentActive.outgoing,
                                        marginPx = marginPx,
                                        gapPx = gapPx,
                                        minTopPx = minTopPx,
                                    )
                                placeable.place(offset.x, offset.y)
                            }
                        },
                ) {
                    Column(
                        horizontalAlignment =
                            if (currentActive.outgoing) Alignment.End else Alignment.Start,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(28.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            tonalElevation = 6.dp,
                            shadowElevation = 8.dp,
                            border =
                                BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                                ),
                        ) {
                            ReactionQuickPickerRow(
                                currentActive = currentActive,
                                pickedEmoji = pickedEmoji,
                                onPickEmoji = { pickedEmoji = it },
                                motionEnabled = motionEnabled,
                            )
                        }
                        RenderOverlayQuickActions(gestures, currentActive)
                    }
                }
            }
        }
    }
}

@Composable
private fun ReactionQuickPickerRow(
    currentActive: MessageOverlayRequest,
    pickedEmoji: String?,
    onPickEmoji: (String) -> Unit,
    motionEnabled: Boolean,
) {
    val context = LocalContext.current
    val view = LocalView.current
    Row(
        Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        val emojis = listOf("👍", "❤️", "😂", "😮", "😢", "🙏")
        emojis.forEachIndexed { index, emoji ->
            val emojiLabel = rememberReactionAccessibilityLabel(emoji)
            val isSelected =
                normalizeReactionEmoji(currentActive.reactions[currentActive.me].orEmpty()) ==
                    normalizeReactionEmoji(emoji)
            val isPicked = pickedEmoji == emoji
            val scaleAnim =
                remember(currentActive.id, index) { Animatable(if (motionEnabled) 0.55f else 1f) }
            val alphaAnim =
                remember(currentActive.id, index) { Animatable(if (motionEnabled) 0f else 1f) }
            LaunchedEffect(currentActive.id, motionEnabled, isPicked) {
                if (!motionEnabled) {
                    scaleAnim.snapTo(1f)
                    alphaAnim.snapTo(1f)
                    return@LaunchedEffect
                }
                if (isPicked) {
                    scaleAnim.animateTo(1.22f, VipiMotion.bouncyMicroSpec(true))
                    return@LaunchedEffect
                }
                if (scaleAnim.value < 0.99f) {
                    delay(index * 18L)
                    launch { alphaAnim.animateTo(1f, VipiMotion.fadeSpec(true)) }
                    scaleAnim.animateTo(1f, VipiMotion.bouncyMicroSpec(true))
                }
            }
            Box(
                Modifier.size(44.dp)
                    .graphicsLayer {
                        scaleX = scaleAnim.value
                        scaleY = scaleAnim.value
                        alpha = alphaAnim.value
                    }
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.primaryContainer
                        else Color.Transparent,
                        CircleShape,
                    )
                    .clickable(
                        role = Role.Button,
                        onClickLabel = emojiLabel,
                    ) {
                        VipiHaptics.reactionPick(view)
                        onPickEmoji(emoji)
                        currentActive.react(emoji)
                    }
                    .semantics {
                        contentDescription = emojiLabel
                        this.selected = isSelected
                    },
                contentAlignment = Alignment.Center,
            ) {
                AnimatedReactionGlyph(
                    emoji = emoji,
                    size = 28.dp,
                    animateTrigger = if (isPicked) "picked:$emoji" else "open:${currentActive.id}",
                    animateOnMount = true,
                    motionEnabled = motionEnabled,
                )
            }
        }
        val plusScale = remember(currentActive.id) { Animatable(if (motionEnabled) 0.55f else 1f) }
        val plusAlpha = remember(currentActive.id) { Animatable(if (motionEnabled) 0f else 1f) }
        LaunchedEffect(currentActive.id, motionEnabled) {
            if (!motionEnabled) {
                plusScale.snapTo(1f)
                plusAlpha.snapTo(1f)
            } else if (plusScale.value < 0.99f) {
                delay(6 * 18L)
                launch { plusAlpha.animateTo(1f, VipiMotion.fadeSpec(true)) }
                plusScale.animateTo(1f, VipiMotion.bouncyMicroSpec(true))
            }
        }
        Box(
            Modifier.padding(start = 4.dp)
                .size(36.dp)
                .graphicsLayer {
                    scaleX = plusScale.value
                    scaleY = plusScale.value
                    alpha = plusAlpha.value
                }
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), CircleShape)
                .clickable(
                    role = Role.Button,
                    onClickLabel = stringResource(R.string.message_more_emoji),
                    onClick = currentActive.openEmojiPicker,
                )
                .semantics {
                    contentDescription = context.getString(R.string.message_more_emoji)
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.Add,
                null,
                Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun ChatGrammarOverlayHost(
    gestures: FullMessageGestures,
    speech: co.fallsoft.vipi.speech.ConversationSpeech?,
    target: String,
    audio: co.fallsoft.vipi.speech.ConversationAutoplay?,
    allowCellularDownloads: Boolean =
        co.fallsoft.vipi.immersion.LocalAllowCellularGrammarDownloads.current,
) {
    val activeTarget = gestures.actions.grammarTarget
    co.fallsoft.vipi.immersion.GrammarOverlayHost(
        target = activeTarget,
        onDismiss = { gestures.actions.grammarTarget = null },
        conversationSpeech = speech,
        conversationTarget = target,
        allowCellularDownloads = allowCellularDownloads,
        onBeforeSpeak = {
            if (audio != null && (audio.enabled || audio.manualMessage != null)) {
                audio.stopPlayback()
            }
        },
        onShrinkToInline =
            if (activeTarget != null) {
                {
                    gestures.actions.inlineGrammarMessageId = activeTarget.messageId
                    gestures.actions.grammarTarget = null
                }
            } else null,
    )
}

@Composable
internal fun MessageReactionOverlayHostWithGrammar(
    gestures: FullMessageGestures,
    speech: co.fallsoft.vipi.speech.ConversationSpeech?,
    target: String,
    audio: co.fallsoft.vipi.speech.ConversationAutoplay?,
    allowCellularDownloads: Boolean =
        co.fallsoft.vipi.immersion.LocalAllowCellularGrammarDownloads.current,
) {
    MessageReactionOverlayHost(gestures)
    ChatGrammarOverlayHost(gestures, speech, target, audio, allowCellularDownloads)
}

@Composable
private fun RenderOverlayQuickActions(
    gestures: FullMessageGestures,
    currentActive: MessageOverlayRequest,
) {
    MessageOverlayQuickActionsBar(
        saved = currentActive.saved,
        onToggleSave = currentActive.onToggleSave,
        onRemindMe = currentActive.onRemindMe,
        onPinDecision = currentActive.onPinDecision,
        onOpenGrammar = resolveOverlayGrammarAction(gestures, currentActive),
        moderationMenu = gestures.actions.moderationMenuFor(currentActive.id),
    )
}

private fun resolveOverlayGrammarAction(
    gestures: FullMessageGestures,
    currentActive: MessageOverlayRequest,
): (() -> Unit)? =
    gestures.actions.grammarActionFor(currentActive.id)?.let { open ->
        {
            currentActive.dismiss()
            open()
        }
    }
