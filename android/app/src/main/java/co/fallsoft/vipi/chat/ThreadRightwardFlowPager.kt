package co.fallsoft.vipi.chat

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Radio
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.mediaradio.LiveRadioPresenceState
import co.fallsoft.vipi.mediaradio.ThreadMediaQueues
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiPalette
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette
import co.fallsoft.vipi.ui.vipiTextFieldColors
import co.fallsoft.vipi.walkieflow.ChatRowSwipeEngine
import co.fallsoft.vipi.walkieflow.HeaderPeekPill
import co.fallsoft.vipi.walkieflow.PlusSheetLayout
import co.fallsoft.vipi.walkieflow.PlusSheetTileDescriptor
import co.fallsoft.vipi.walkieflow.ThreadComposerDraft
import co.fallsoft.vipi.walkieflow.ThreadFlowPane
import co.fallsoft.vipi.walkieflow.ThreadGestureOutcomeKind
import co.fallsoft.vipi.walkieflow.WalkieFlowPolicy
import kotlin.math.roundToInt

/**
 * Floor `0` In-Thread Rightward Flow Pager (`Chat -> Plans & Play -> Media, Radio & Capsules`) with
 * strict OS edge-back protection, RTL mirroring, bubble swipe-to-reply detent isolation, header
 * peek switch, 3-row `+` drawer, and flat tactile Guava & Ink surfaces.
 */
@Composable
fun ThreadRightwardFlowPager(
    state: ThreadRightwardFlowUiState,
    actions: ThreadRightwardFlowActions,
    modifier: Modifier = Modifier,
    controller: ThreadRightwardFlowController =
        remember(state.threadId) { ThreadRightwardFlowController(state.threadId) },
    reduceMotionOverride: Boolean? = null,
    chatTranscriptContent: (@Composable (PaddingValues) -> Unit)? = null,
) {
    val palette = vipiPalette()
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val systemMotion = rememberVipiMotionEnabled()
    val reduceMotion = reduceMotionOverride ?: !systemMotion
    val view = LocalView.current
    val density = LocalDensity.current

    val queues =
        remember(state, controller.musicCursor, controller.youtubeCursor) {
            controller.deriveMediaQueues(state)
        }
    val radioPresence =
        remember(state, queues) { controller.deriveLiveRadioPresence(state, queues) }

    BackHandler(
        enabled = controller.activePane != ThreadFlowPane.CHAT || controller.isPlusSheetOpen
    ) {
        val prevPane = controller.activePane
        if (
            controller.stepBackOnePaneOrCloseSheet(reduceMotion) &&
                controller.activePane != prevPane
        ) {
            if (!reduceMotion) VipiHaptics.selectionTick(view)
            actions.onPaneChanged(controller.activePane)
        }
    }

    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxSize()
                .background(palette.canvas)
                .testTag("thread-rightward-flow-${state.threadId}")
    ) {
        val widthPx = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
        var startFraction by remember { mutableFloatStateOf(0.5f) }
        var dragDxPx by remember { mutableFloatStateOf(0f) }

        Column(
            modifier =
                Modifier.fillMaxSize().pointerInput(
                    state.threadId,
                    isRtl,
                    reduceMotion,
                    widthPx,
                ) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            startFraction = (offset.x / widthPx).coerceIn(0f, 1f)
                            dragDxPx = 0f
                        },
                        onHorizontalDrag = { change, amount ->
                            dragDxPx += amount
                            if (
                                !controller.shouldAllowSystemBackPop(
                                    isRtl,
                                    startFraction.toDouble(),
                                )
                            ) {
                                change.consume()
                            }
                        },
                        onDragEnd = {
                            val rawDxDp = with(density) { dragDxPx.toDp().value.roundToInt() }
                            val res =
                                controller.evaluateAndCommitHorizontalSwipe(
                                    isRtl = isRtl,
                                    touchStartXFraction = startFraction.toDouble(),
                                    rawDxDp = rawDxDp,
                                    rawDyDp = 0,
                                    velocityXDpPerSec = rawDxDp * 4,
                                    reduceMotion = reduceMotion,
                                )
                            if (res.emitsHapticTick) VipiHaptics.selectionTick(view)
                            when (res.outcome) {
                                ThreadGestureOutcomeKind.SYSTEM_BACK_POP_TO_CHAT_LIST ->
                                    actions.onSystemBackPopToChatList()
                                ThreadGestureOutcomeKind.STEP_PANE_FORWARD,
                                ThreadGestureOutcomeKind.STEP_PANE_BACKWARD ->
                                    actions.onPaneChanged(res.targetPane)
                                else -> Unit
                            }
                        },
                    )
                }
        ) {
            ThreadFlowTopHeader(
                state = state,
                pills = controller.headerPills(),
                palette = palette,
                onOpenProfileSheet = actions.onOpenThreadProfileSheet,
                onSelectPill = { pane ->
                    val tr = controller.selectHeaderPill(pane, reduceMotion)
                    if (tr.emitsHapticTick) VipiHaptics.selectionTick(view)
                    actions.onPaneChanged(tr.targetPane)
                },
            )

            AnimatedContent(
                targetState = controller.activePane,
                transitionSpec = {
                    if (reduceMotion) {
                        fadeIn(
                                tween(
                                    WalkieFlowPolicy.MOTION_REDUCED_FADE_MS,
                                    easing = LinearEasing,
                                )
                            )
                            .togetherWith(
                                fadeOut(
                                    tween(
                                        WalkieFlowPolicy.MOTION_REDUCED_FADE_MS,
                                        easing = LinearEasing,
                                    )
                                )
                            )
                    } else {
                        val forward = targetState.index >= initialState.index
                        val dir = (if (forward) 1 else -1) * ChatRowSwipeEngine.directionSign(isRtl)
                        slideInHorizontally(tween(WalkieFlowPolicy.MOTION_SPRING_MS)) { w ->
                                (w * 0.22f * dir).roundToInt()
                            }
                            .plus(fadeIn(tween(WalkieFlowPolicy.MOTION_SPRING_MS)))
                            .togetherWith(
                                slideOutHorizontally(tween(WalkieFlowPolicy.MOTION_SPRING_MS)) { w
                                        ->
                                        (-w * 0.22f * dir).roundToInt()
                                    }
                                    .plus(fadeOut(tween(WalkieFlowPolicy.MOTION_SPRING_MS)))
                            )
                    }
                },
                modifier = Modifier.weight(1f).fillMaxWidth(),
                label = "ThreadRightwardPaneContent",
            ) { pane ->
                when (pane) {
                    ThreadFlowPane.CHAT ->
                        ThreadChatOriginPane(
                            state = state,
                            controller = controller,
                            radioPresence = radioPresence,
                            queues = queues,
                            reduceMotion = reduceMotion,
                            palette = palette,
                            actions = actions,
                            chatTranscriptContent = chatTranscriptContent,
                        )
                    ThreadFlowPane.PLANS_AND_PLAY ->
                        ThreadPlansAndPlayPane(
                            state = state,
                            palette = palette,
                            onSelectPlanAction = actions.onPlanActionSelected,
                        )
                    ThreadFlowPane.MEDIA_RADIO_CAPSULES ->
                        ThreadMediaRadioCapsulesPane(
                            state = state,
                            controller = controller,
                            queues = queues,
                            radioPresence = radioPresence,
                            palette = palette,
                            actions = actions,
                        )
                }
            }
        }
    }
}

@Composable
private fun ThreadFlowTopHeader(
    state: ThreadRightwardFlowUiState,
    pills: List<HeaderPeekPill>,
    palette: VipiPalette,
    onOpenProfileSheet: () -> Unit,
    onSelectPill: (ThreadFlowPane) -> Unit,
) {
    val contactSheetA11y = stringResource(R.string.floor0_flow_contact_sheet_a11y)
    Column(modifier = Modifier.fillMaxWidth().background(palette.canvas)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier =
                    Modifier.weight(1f, fill = false)
                        .clip(RoundedCornerShape(10.dp))
                        .semantics {
                            contentDescription = contactSheetA11y
                            role = Role.Button
                        }
                        .clickable(onClick = onOpenProfileSheet)
                        .padding(end = 8.dp, top = 2.dp, bottom = 2.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.size(36.dp)
                            .clip(CircleShape)
                            .background(
                                palette.avatars[state.avatarSlot.mod(palette.avatars.size)]
                            ),
                ) {
                    Text(
                        text = state.avatarMonogram,
                        color = palette.avatarInk,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Column {
                    Text(
                        text = state.threadTitle,
                        color = palette.ink,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (state.threadSubtitle.isNotBlank()) {
                        Text(
                            text = state.threadSubtitle,
                            color = palette.secondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                pills.forEach { pill ->
                    HeaderPeekPillButton(pill = pill, palette = palette) { onSelectPill(pill.pane) }
                }
            }
        }
        HorizontalDivider(color = palette.separator, thickness = 0.75.dp)
    }
}

@Composable
private fun HeaderPeekPillButton(
    pill: HeaderPeekPill,
    palette: VipiPalette,
    onClick: () -> Unit,
) {
    val label =
        when (pill.pane) {
            ThreadFlowPane.CHAT -> stringResource(R.string.floor0_flow_pill_chat)
            ThreadFlowPane.PLANS_AND_PLAY -> stringResource(R.string.floor0_flow_pill_plans)
            ThreadFlowPane.MEDIA_RADIO_CAPSULES -> stringResource(R.string.floor0_flow_pill_media)
        }
    Box(
        modifier =
            Modifier.testTag("thread-flow-pill-${pill.id}")
                .clip(RoundedCornerShape(999.dp))
                .background(if (pill.isActive) palette.subdued else Color.Transparent)
                .clickable(onClick = onClick)
                .padding(horizontal = 11.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            color = if (pill.isActive) palette.ink else palette.secondary,
            fontSize = 13.sp,
            fontWeight = if (pill.isActive) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun ThreadChatOriginPane(
    state: ThreadRightwardFlowUiState,
    controller: ThreadRightwardFlowController,
    radioPresence: LiveRadioPresenceState,
    queues: ThreadMediaQueues,
    reduceMotion: Boolean,
    palette: VipiPalette,
    actions: ThreadRightwardFlowActions,
    chatTranscriptContent: (@Composable (PaddingValues) -> Unit)?,
) {
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val view = LocalView.current

    Column(modifier = Modifier.fillMaxSize()) {
        if (radioPresence.activeCount > 0) {
            AmbientLiveRadioPresenceBanner(
                presence = radioPresence,
                palette = palette,
                onTuneIn = {
                    controller.tuneInLiveRadio(state, queues, radioPresence)?.let { target ->
                        VipiHaptics.selectionTick(view)
                        actions.onTuneInLiveRadio(target)
                    }
                },
            )
            HorizontalDivider(color = palette.separator, thickness = 0.75.dp)
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (chatTranscriptContent != null) {
                chatTranscriptContent(PaddingValues(horizontal = 16.dp, vertical = 10.dp))
            } else {
                DefaultChatBubbleList(
                    bubbles = state.chatBubbles,
                    controller = controller,
                    isRtl = isRtl,
                    reduceMotion = reduceMotion,
                    palette = palette,
                    nowMs = state.nowMs,
                    onReplyArmed = actions.onReplyToMessage,
                )
            }
        }

        AnimatedVisibility(visible = controller.isPlusSheetOpen && state.isTrustedThread) {
            val layout =
                remember(state.isTrustedThread, state.newlyUnlockedSparkleTileIds) {
                    controller.plusSheetCatalog(
                        isTrustedThread = state.isTrustedThread,
                        newlyUnlockedSparkleTileIds = state.newlyUnlockedSparkleTileIds,
                    )
                }
            CompactThreeRowPlusSheet(
                layout = layout,
                palette = palette,
                onSelectTile = { tile ->
                    controller.selectPlusTile(tile, reduceMotion)
                    if (!reduceMotion) VipiHaptics.selectionTick(view)
                    actions.onPlusTileSelected(tile)
                    actions.onPaneChanged(tile.targetPane)
                },
            )
        }

        ThreadComposerFooter(
            draft = controller.composerDraft,
            isTrustedThread = state.isTrustedThread,
            isPlusOpen = controller.isPlusSheetOpen,
            palette = palette,
            onTogglePlus = { controller.togglePlusSheet(state.isTrustedThread) },
            onDraftChange = { next -> controller.updateDraft(text = next, nowMs = state.nowMs) },
            onClearReply = {
                controller.updateDraft(
                    text = controller.composerDraft.text,
                    replyToMessageId = null,
                    nowMs = state.nowMs,
                )
            },
            onSend = {
                controller.consumeDraftForSend(state.nowMs)?.let { committed ->
                    VipiHaptics.sendCommit(view)
                    actions.onSendDraft(committed)
                }
            },
        )
    }
}

@Composable
internal fun AmbientLiveRadioPresenceBanner(
    presence: LiveRadioPresenceState,
    palette: VipiPalette,
    onTuneIn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val leadName = presence.leadListenerName.orEmpty()
    val pillLabel =
        if (!presence.leadTrackTitle.isNullOrBlank()) {
            stringResource(
                R.string.floor0_radio_pill_track,
                presence.activeCount,
                leadName,
                presence.leadTrackTitle!!,
            )
        } else {
            stringResource(R.string.floor0_radio_pill_single, presence.activeCount, leadName)
        }

    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clickable(onClick = onTuneIn)
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .testTag("ambient-live-radio-pill"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = Icons.Outlined.Radio,
            contentDescription = null,
            tint = palette.action,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = pillLabel,
            color = palette.ink,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = stringResource(R.string.floor0_radio_tune_in),
            color = palette.action,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun DefaultChatBubbleList(
    bubbles: List<ThreadFlowChatBubbleItem>,
    controller: ThreadRightwardFlowController,
    isRtl: Boolean,
    reduceMotion: Boolean,
    palette: VipiPalette,
    nowMs: Long,
    onReplyArmed: (String) -> Unit,
) {
    val density = LocalDensity.current
    val view = LocalView.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(bubbles, key = { it.messageId }) { bubble ->
            val offsetDp =
                if (controller.activeReplyBubbleId == bubble.messageId) {
                    controller.activeBubbleReplyOffsetDp
                } else {
                    0
                }
            val signedPx =
                with(density) {
                    (offsetDp * ChatRowSwipeEngine.directionSign(isRtl)).dp.roundToPx()
                }
            var rawDxPx by remember(bubble.messageId) { mutableFloatStateOf(0f) }

            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .offset { IntOffset(signedPx, 0) }
                        .pointerInput(bubble.messageId, isRtl, reduceMotion) {
                            detectHorizontalDragGestures(
                                onDragStart = { rawDxPx = 0f },
                                onHorizontalDrag = { change, amount ->
                                    change.consume()
                                    rawDxPx += amount
                                    val dxDp = with(density) { rawDxPx.toDp().value.roundToInt() }
                                    val res =
                                        controller.onBubbleDragStep(
                                            messageId = bubble.messageId,
                                            rawDxDp = dxDp,
                                            rawDyDp = 0,
                                            isRtl = isRtl,
                                            reduceMotion = reduceMotion,
                                        )
                                    if (res.emitsHapticTick) VipiHaptics.swipeThresholdArm(view)
                                },
                                onDragEnd = {
                                    controller.onBubbleDragRelease(nowMs)?.let(onReplyArmed)
                                },
                            )
                        },
                horizontalArrangement =
                    if (bubble.isOutgoing) Arrangement.End else Arrangement.Start,
            ) {
                ChatBubbleCard(bubble = bubble, palette = palette)
            }
        }
    }
}

@Composable
private fun ChatBubbleCard(
    bubble: ThreadFlowChatBubbleItem,
    palette: VipiPalette,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (bubble.isOutgoing) palette.outgoing else palette.incoming,
        border =
            BorderStroke(
                1.dp,
                if (bubble.isOutgoing) palette.outgoingOutline else palette.incomingOutline,
            ),
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)) {
            Text(
                text = bubble.text,
                color = if (bubble.isOutgoing) palette.outgoingInk else palette.ink,
                fontSize = 15.sp,
            )
            Text(
                text = bubble.timestampLabel,
                color = if (bubble.isOutgoing) palette.outgoingSecondary else palette.secondary,
                fontSize = 11.sp,
            )
        }
    }
}

@Composable
private fun CompactThreeRowPlusSheet(
    layout: PlusSheetLayout,
    palette: VipiPalette,
    onSelectTile: (PlusSheetTileDescriptor) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().background(palette.surface).testTag("thread-plus-sheet")
    ) {
        HorizontalDivider(color = palette.separator, thickness = 0.75.dp)
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            layout.rows.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    row.tiles.forEach { tile ->
                        PlusSheetTileButton(
                            tile = tile,
                            palette = palette,
                            modifier = Modifier.weight(1f),
                            onClick = { onSelectTile(tile) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlusSheetTileButton(
    tile: PlusSheetTileDescriptor,
    palette: VipiPalette,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            modifier
                .clip(RoundedCornerShape(10.dp))
                .background(palette.subdued)
                .clickable(onClick = onClick)
                .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(
            text = localizedPlusTileTitle(tile.id),
            color = palette.ink,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (tile.hasSparkleDot) {
            Spacer(Modifier.width(4.dp))
            Box(Modifier.size(5.dp).clip(CircleShape).background(palette.action))
        }
    }
}

@Composable
private fun localizedPlusTileTitle(id: String): String =
    when (id) {
        "photo_video" -> stringResource(R.string.floor0_plus_tile_photo_video)
        "cutout_stickers" -> stringResource(R.string.floor0_plus_tile_cutout_stickers)
        "layered_collage" -> stringResource(R.string.floor0_plus_tile_collage)
        "spoiler_veil" -> stringResource(R.string.floor0_plus_tile_spoiler)
        "trip_planner" -> stringResource(R.string.floor0_plus_tile_trip)
        "event_invite" -> stringResource(R.string.floor0_plus_tile_event)
        "tab_split" -> stringResource(R.string.floor0_plus_tile_tab_split)
        "checklist_availability" -> stringResource(R.string.floor0_plus_tile_checklist)
        "time_capsule" -> stringResource(R.string.floor0_plus_tile_time_capsule)
        "field_note" -> stringResource(R.string.floor0_plus_tile_field_note)
        "lucky_envelope" -> stringResource(R.string.floor0_plus_tile_lucky_envelope)
        else -> stringResource(R.string.floor0_plus_tile_party_games)
    }

@Composable
private fun ThreadComposerFooter(
    draft: ThreadComposerDraft,
    isTrustedThread: Boolean,
    isPlusOpen: Boolean,
    palette: VipiPalette,
    onTogglePlus: () -> Unit,
    onDraftChange: (String) -> Unit,
    onClearReply: () -> Unit,
    onSend: () -> Unit,
) {
    val openActionsA11y = stringResource(R.string.floor0_plus_open_a11y)
    Column(modifier = Modifier.fillMaxWidth().background(palette.canvas)) {
        HorizontalDivider(color = palette.separator, thickness = 0.75.dp)
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            if (draft.replyToMessageId != null) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.AutoMirrored.Outlined.Reply,
                        contentDescription = null,
                        tint = palette.action,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = draft.replyToMessageId!!,
                        color = palette.secondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onClearReply, modifier = Modifier.size(24.dp)) {
                        Icon(
                            Icons.Outlined.Close,
                            contentDescription = null,
                            tint = palette.secondary,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (isTrustedThread) {
                    IconButton(
                        onClick = onTogglePlus,
                        modifier =
                            Modifier.size(38.dp)
                                .clip(CircleShape)
                                .background(if (isPlusOpen) palette.action else palette.subdued)
                                .testTag("thread-plus-toggle"),
                    ) {
                        Icon(
                            imageVector =
                                if (isPlusOpen) Icons.Outlined.Close else Icons.Outlined.Add,
                            contentDescription = openActionsA11y,
                            tint = if (isPlusOpen) palette.onAction else palette.ink,
                        )
                    }
                }

                OutlinedTextField(
                    value = draft.text,
                    onValueChange = onDraftChange,
                    placeholder = {
                        Text(
                            stringResource(R.string.floor0_composer_placeholder),
                            fontSize = 14.sp,
                        )
                    },
                    singleLine = true,
                    colors = vipiTextFieldColors(),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.weight(1f),
                )

                if (draft.isNonEmpty) {
                    IconButton(
                        onClick = onSend,
                        modifier =
                            Modifier.size(38.dp).clip(CircleShape).background(palette.action),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PlayArrow,
                            contentDescription = null,
                            tint = palette.onAction,
                        )
                    }
                }
            }
        }
    }
}
