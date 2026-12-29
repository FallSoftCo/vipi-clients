package co.fallsoft.vipi.chat

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import co.fallsoft.vipi.R
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.PracticeLanguageSwitcher
import co.fallsoft.vipi.immersion.hasConversationVoiceUpgradeBanner
import co.fallsoft.vipi.immersion.shouldShowSpeechPreparationHelp
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.notifications.ReplyNotificationEducation
import co.fallsoft.vipi.speech.ConversationAutoplay
import co.fallsoft.vipi.speech.SpeechPlayback
import co.fallsoft.vipi.speech.SpeechState
import java.lang.ref.WeakReference
import java.util.UUID
import kotlin.math.ceil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Match Compose1.9.3's Android paragraph resolver: enlarged text preserves line-height/font-size
 * proportions instead of independently scaling larger sp. Round outward in physical pixels before
 * adding unchanged Material padding.
 */
internal fun Density.resolvedComposeLineHeight(style: TextStyle): Dp {
    require(
        style.fontSize.type == TextUnitType.Sp &&
            style.lineHeight.type == TextUnitType.Sp &&
            style.fontSize.value > 0
    )
    val fontPx = style.fontSize.toPx()
    val linePx =
        if (fontScale > 1.05f) style.lineHeight.value / fontPx.toSp().value * fontPx
        else style.lineHeight.toPx()
    return ceil(linePx).toDp()
}

internal val EmbeddedMessageVerticalPadding = 12.dp

internal suspend fun LazyListState.animateOrJumpToItem(
    index: Int,
    scrollOffset: Int = 0,
    motionEnabled: Boolean,
) {
    val target = index.coerceAtLeast(0)
    val layout = layoutInfo
    val first = firstVisibleItemIndex
    val last = layout.visibleItemsInfo.lastOrNull()?.index ?: first
    val distance =
        when {
            target < first -> first - target
            target > last -> target - last
            else -> 0
        }
    if (motionEnabled && distance <= 15) {
        animateScrollToItem(target, scrollOffset)
    } else {
        scrollToItem(target, scrollOffset)
    }
}

/**
 * Keeps a bottom-following LazyColumn anchored through viewport height changes when no custom
 * tail-positioning loop owns the list (for example in Group conversations).
 */
@Composable
internal fun BottomAnchoredTimeline(
    list: LazyListState,
    followingLatest: Boolean,
    hasMessages: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val latestFollowing by rememberUpdatedState(followingLatest)
    val latestHasMessages by rememberUpdatedState(hasMessages)
    LaunchedEffect(list) {
        var previousHeight = 0
        snapshotFlow { list.layoutInfo.viewportSize.height }
            .collect { nextHeight ->
                if (
                    previousHeight > 0 &&
                        nextHeight > 0 &&
                        previousHeight != nextHeight &&
                        latestFollowing &&
                        latestHasMessages &&
                        !list.isScrollInProgress
                ) {
                    val lastIndex = (list.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
                    // Viewport height changes frame-by-frame during IME or quote animations;
                    // snap each frame directly to avoid double-easing lag.
                    list.scrollToItem(lastIndex)
                }
                if (nextHeight > 0) previousHeight = nextHeight
            }
    }
    Box(modifier = modifier) { content() }
}

/**
 * Keep opposing messages together on wide screens without narrowing the scrolling/gesture surface
 * or changing the available width on phones.
 */
@Composable
internal fun ConversationTranscriptItem(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = 644.dp).fillMaxWidth()) { content() }
    }
}

internal suspend fun revealNewestTimelineMessage(
    list: LazyListState,
    messages: () -> List<ChatItem>,
    isFollowingLatest: () -> Boolean,
    messageTextInset: Int,
    motionEnabled: Boolean = true,
    animateScroll: Boolean = motionEnabled,
    onPositioningChanged: (Boolean) -> Unit,
) {
    val newest = messages().lastOrNull() ?: return
    if (!isFollowingLatest() || list.isScrollInProgress) return
    fun showLeadingEdgeIfOversized(): Boolean {
        val layout = list.layoutInfo
        val row = layout.visibleItemsInfo.firstOrNull { it.key == newest.id } ?: return false
        // The footer spacer/gap and both list paddings also consume the
        // physical viewport. A row can fit its raw height while its first
        // text line is pushed under the toolbar by bottom-follow scrolling.
        val trailingEnd =
            layout.visibleItemsInfo
                .filter { it.index > row.index }
                .maxOfOrNull { it.offset + it.size } ?: (row.offset + row.size)
        val trailingExtent = (trailingEnd - row.offset - row.size).coerceAtLeast(0)
        val usableHeight =
            (layout.viewportSize.height -
                    layout.beforeContentPadding -
                    layout.afterContentPadding -
                    trailingExtent)
                .coerceAtLeast(0)
        if (layout.viewportSize.height <= 0 || row.size <= usableHeight) return false
        // A long row cannot fit together with its metadata/audio. Show its
        // leading text instead of its decorative top padding or trailing controls
        // visible. This non-scrolling remeasure preserves follow intent;
        // an actual reader drag still opts out through the observer below.
        list.requestScrollToItem(row.index, layout.beforeContentPadding + messageTextInset)
        return true
    }
    onPositioningChanged(true)
    try {
        // Reuse a measured oversized row directly on IME/paragraph resize;
        // do not bounce it to the bottom on every layout observation.
        if (showLeadingEdgeIfOversized()) {
            return
        }
        list.animateOrJumpToItem(
            (list.layoutInfo.totalItemsCount - 1).coerceAtLeast(0),
            motionEnabled = animateScroll && motionEnabled,
        )
        if (
            isFollowingLatest() &&
                !list.isScrollInProgress &&
                messages().lastOrNull()?.id == newest.id
        ) {
            showLeadingEdgeIfOversized()
        }
    } finally {
        onPositioningChanged(false)
    }
}

@Composable
internal fun DirectTimelineScrollObservers(
    list: LazyListState,
    peer: UUID,
    messages: List<ChatItem>,
    followingLatest: Boolean,
    positioningLatest: Boolean,
    onFollowingLatestChange: (Boolean) -> Unit,
    onRevealNewest: suspend (Boolean) -> Unit,
) {
    val latestMessages by rememberUpdatedState(messages)
    val latestFollowing by rememberUpdatedState(followingLatest)
    val latestPositioning by rememberUpdatedState(positioningLatest)
    val latestReveal by rememberUpdatedState(onRevealNewest)
    LaunchedEffect(list, peer) {
        snapshotFlow {
            val layout = list.layoutInfo
            val last = layout.visibleItemsInfo.lastOrNull()
            val nearBottom =
                last != null && layout.viewportSize.height > 0 && !list.canScrollForward
            // scrollToItem updates requested state before the next measure.
            // An old bottom layout must not undo an explicit jump to history.
            Triple(
                list.isScrollInProgress && !latestPositioning,
                nearBottom,
                layout.visibleItemsInfo.firstOrNull()?.index == list.firstVisibleItemIndex,
            )
        }
            .collect { (scrolling, nearBottom, measuredPosition) ->
                // Content insertion alone must not revoke the reader's choice to
                // follow latest. Only scrolling can move that choice away.
                if (measuredPosition && (scrolling || nearBottom))
                    onFollowingLatestChange(nearBottom)
            }
    }
    LaunchedEffect(list, peer) {
        data class Row(val key: Any, val index: Int, val offset: Int, val size: Int)
        data class Viewport(
            val height: Int,
            val start: Int,
            val end: Int,
            val rows: List<Row>,
            val firstIndex: Int,
            val firstScrollOffset: Int,
        )
        var previous: Viewport? = null
        fun measuredViewport(): Viewport {
            val layout = list.layoutInfo
            return Viewport(
                layout.viewportSize.height,
                layout.viewportStartOffset,
                layout.viewportEndOffset,
                layout.visibleItemsInfo.map { Row(it.key, it.index, it.offset, it.size) },
                list.firstVisibleItemIndex,
                list.firstVisibleItemScrollOffset,
            )
        }
        // Finish an admitted correction before observing the next conflated
        // layout; another prepared row must not cancel and lose its anchor.
        snapshotFlow { measuredViewport() }
            .collect { current ->
                val before = previous
                previous = current
                if (before == null) return@collect
                // New keys alone represent scrolling/paging, not a row reflow.
                val sharedSizeChanged =
                    current.rows.any { row ->
                        before.rows
                            .firstOrNull { it.key == row.key }
                            ?.let { it.size != row.size } == true
                    }
                val resized =
                    before.height > 0 &&
                        before.rows.isNotEmpty() &&
                        (before.height != current.height || sharedSizeChanged)
                if (
                    resized &&
                        latestFollowing &&
                        !list.isScrollInProgress &&
                        latestMessages.isNotEmpty()
                ) {
                    val heightChanged = before.height != current.height
                    withFrameNanos {}
                    if (
                        latestFollowing && !list.isScrollInProgress && latestMessages.isNotEmpty()
                    ) {
                        latestReveal(!heightChanged)
                    }
                } else if (
                    sharedSizeChanged &&
                        before.height == current.height &&
                        !latestFollowing &&
                        !list.isScrollInProgress
                ) {
                    // Keeping a clipped first row's top fixed still moves the
                    // readable row below it when that clipped row gains word slots.
                    // Preserve the prior first fully visible MESSAGE row instead.
                    val anchor =
                        before.rows.firstOrNull {
                            it.key is UUID &&
                                it.offset >= before.start &&
                                it.offset + it.size <= before.end
                        }
                    val moved = anchor?.let { saved ->
                        current.rows.firstOrNull { it.key == saved.key }
                    }
                    if (anchor != null && moved != null && moved.offset != anchor.offset) {
                        withFrameNanos {}
                        // An intervening reader gesture or jump always wins.
                        if (
                            !latestFollowing &&
                                !list.isScrollInProgress &&
                                list.firstVisibleItemIndex == current.firstIndex &&
                                list.firstVisibleItemScrollOffset == current.firstScrollOffset
                        ) {
                            try {
                                list.scrollToItem(moved.index, -anchor.offset)
                            } catch (cancelled: CancellationException) {
                                // User input may interrupt this default-priority
                                // scroll without ending future resize observation.
                                if (!currentCoroutineContext().isActive) throw cancelled
                            }
                            // Do not interpret our own correction as fresh drift.
                            previous = measuredViewport()
                        }
                    }
                }
            }
    }
}

@Composable
internal fun deliveryLabel(state: String, outgoing: Boolean = true) =
    stringResource(deliveryLabelRes(state, outgoing))

internal fun deliveryLabelRes(state: String, outgoing: Boolean = true): Int =
    when (state) {
        "read" -> if (outgoing) R.string.delivery_read else R.string.delivery_received
        "delivered",
        "received" -> if (outgoing) R.string.delivery_delivered else R.string.delivery_received
        "accepted" -> R.string.delivery_sent
        "expired" -> R.string.delivery_expired
        "failed" -> R.string.delivery_failed
        "cancelled" -> R.string.delivery_stopped
        "imported" -> R.string.delivery_imported
        "queued",
        "pending" -> R.string.delivery_waiting
        else -> if (outgoing) R.string.delivery_unknown else R.string.delivery_received
    }

internal suspend fun jumpToQuotedTimelineMessage(
    chat: ChatSession,
    peer: UUID,
    row: ChatItem,
    list: LazyListState,
    currentMessages: () -> List<ChatItem>,
    onMessagesUpdate: (List<ChatItem>) -> Unit,
    onEarlierAvailable: (Boolean) -> Unit,
    onHighlight: (UUID) -> Unit,
    motionEnabled: Boolean = true,
    unreadDigest: UnreadDigest? = null,
) {
    var messages = currentMessages()
    var before = messages.minOfOrNull { it.cursor }
    val older = mutableListOf<ChatItem>()
    while (before != null && before > row.cursor && messages.none { it.id == row.id }) {
        val page = withContext(Dispatchers.IO) { chat.messages(peer, before) }
        if (page.isEmpty()) break
        older.addAll(page)
        before = page.minOfOrNull { it.cursor }
        onEarlierAvailable(page.size == 50)
    }
    if (older.isNotEmpty()) {
        messages = (older + messages).distinctBy { it.id }.sortedWith(ChatItem.ascendingComparator)
        onMessagesUpdate(messages)
    }
    val entries =
        buildTimelineEntries(messages, { it.createdAt }, { it.id }, unreadDigest = unreadDigest)
    val targetIndex = timelineItemIndexForId(entries, row.id, leadingItemCount = 1)
    if (targetIndex >= 0) {
        onHighlight(row.id)
        if (older.isNotEmpty()) withFrameNanos {}
        list.animateOrJumpToItem(targetIndex, motionEnabled = motionEnabled)
    }
}

internal data class EarlierTimelinePageResult(
    val merged: List<ChatItem>,
    val newOlderItems: List<ChatItem>,
    val earlierAvailable: Boolean,
    val targetIndex: Int,
)

internal fun mergeNewOlderTimelineItems(
    newOlderItems: List<ChatItem>,
    latestMessages: List<ChatItem>,
    anchorKey: Any?,
    unreadDigest: UnreadDigest?,
): Pair<List<ChatItem>, Int> {
    val latestIds = latestMessages.mapTo(HashSet(latestMessages.size)) { it.id }
    val merged =
        (newOlderItems.filter { it.id !in latestIds } + latestMessages).sortedWith(
            ChatItem.ascendingComparator
        )
    val targetIndex =
        if (anchorKey != null) {
            val entries =
                buildTimelineEntries(
                    merged,
                    { it.createdAt },
                    { it.id },
                    unreadDigest = unreadDigest,
                )
            timelineItemIndexForId(entries, anchorKey, leadingItemCount = 1)
        } else {
            -1
        }
    return merged to targetIndex
}

internal suspend fun fetchAndMergeEarlierTimelinePage(
    ioDispatcher: kotlinx.coroutines.CoroutineDispatcher,
    currentMessages: List<ChatItem>,
    anchorKey: Any?,
    unreadDigest: UnreadDigest?,
    fetchPage: (beforeCursor: String?) -> List<ChatItem>,
): EarlierTimelinePageResult =
    withContext(ioDispatcher) {
        val existing = currentMessages.mapTo(HashSet(currentMessages.size)) { it.id }
        val beforeCursor = currentMessages.minOfOrNull { it.cursor }
        val page = fetchPage(beforeCursor)
        val newOlderItems = page.filter { it.id !in existing }
        val (merged, targetIndex) =
            mergeNewOlderTimelineItems(newOlderItems, currentMessages, anchorKey, unreadDigest)
        EarlierTimelinePageResult(
            merged = merged,
            newOlderItems = newOlderItems,
            earlierAvailable = page.size == 50,
            targetIndex = targetIndex,
        )
    }

internal suspend fun loadEarlierTimelineMessages(
    context: Context,
    chat: ChatSession,
    peer: UUID,
    list: LazyListState,
    currentMessages: () -> List<ChatItem>,
    onMessagesUpdate: (List<ChatItem>) -> Unit,
    onEarlierAvailable: (Boolean) -> Unit,
    onFollowingLatestChange: (Boolean) -> Unit,
    onError: (String) -> Unit,
    unreadDigest: UnreadDigest? = null,
) {
    try {
        val snapshot = currentMessages()
        val existing = snapshot.mapTo(HashSet(snapshot.size)) { it.id }
        val anchor = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key in existing }
        val result =
            fetchAndMergeEarlierTimelinePage(
                ioDispatcher = chat.ioDispatcher,
                currentMessages = snapshot,
                anchorKey = anchor?.key,
                unreadDigest = unreadDigest,
                fetchPage = { before -> chat.messages(peer, before) },
            )
        var mergedBase = snapshot
        var finalResult = result
        while (true) {
            val latest = currentMessages()
            if (latest === mergedBase) break
            val (remerged, targetIndex) =
                withContext(chat.ioDispatcher) {
                    mergeNewOlderTimelineItems(
                        result.newOlderItems,
                        latest,
                        anchor?.key,
                        unreadDigest,
                    )
                }
            mergedBase = latest
            finalResult = result.copy(merged = remerged, targetIndex = targetIndex)
        }
        onMessagesUpdate(finalResult.merged)
        onEarlierAvailable(finalResult.earlierAvailable)
        if (anchor != null) {
            onFollowingLatestChange(false)
            if (finalResult.targetIndex >= 0) {
                list.requestScrollToItem(finalResult.targetIndex, -anchor.offset)
            }
        }
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Exception) {
        onError(context.getString(R.string.chat_earlier_open_failed))
    }
}

@Composable
internal fun rememberLoadEarlierTimelineAction(
    context: Context,
    chat: ChatSession,
    peer: UUID,
    list: LazyListState,
    scope: kotlinx.coroutines.CoroutineScope,
    currentMessages: () -> List<ChatItem>,
    onMessagesUpdate: (List<ChatItem>) -> Unit,
    onEarlierAvailable: (Boolean) -> Unit,
    onFollowingLatestChange: (Boolean) -> Unit,
    onError: (String) -> Unit,
    unreadDigest: () -> UnreadDigest?,
): () -> Unit {
    var activeJob by remember(peer) { mutableStateOf<Job?>(null) }
    DisposableEffect(peer) {
        onDispose {
            activeJob?.cancel()
            activeJob = null
        }
    }
    return {
        if (activeJob?.isActive != true) {
            var launched: Job? = null
            launched = scope.launch {
                try {
                    loadEarlierTimelineMessages(
                        context = context,
                        chat = chat,
                        peer = peer,
                        list = list,
                        currentMessages = currentMessages,
                        onMessagesUpdate = onMessagesUpdate,
                        onEarlierAvailable = onEarlierAvailable,
                        onFollowingLatestChange = onFollowingLatestChange,
                        onError = onError,
                        unreadDigest = unreadDigest(),
                    )
                } finally {
                    if (activeJob === launched) activeJob = null
                }
            }
            activeJob = launched
        }
    }
}

/**
 * Shared edge-to-edge inset policy for conversation screens: `Scaffold` applies only vertical
 * insets so water/canvas backgrounds bleed horizontally behind landscape gesture/nav bars, while
 * interactive chrome and message rows apply horizontal system-bar + cutout insets.
 */
internal object ConversationWindowInsets {
    val scaffoldSides: WindowInsetsSides = WindowInsetsSides.Vertical
    val horizontalContentSides: WindowInsetsSides = WindowInsetsSides.Horizontal

    @Composable
    fun horizontalContent(): WindowInsets =
        WindowInsets.systemBars.union(WindowInsets.displayCutout).only(horizontalContentSides)
}

internal fun hasFriendConversationStatus(
    context: Context,
    chat: ChatSession,
    peer: UUID,
    target: String,
    downloadsEnabled: Boolean,
    hasReplyInvitation: Boolean,
    rejectedDraftEdit: Boolean,
    messageTooLong: Boolean,
    showVoiceHelp: Boolean,
    speech: SpeechPlayback,
    error: String?,
    translation: ConversationTranslation?,
    switcher: PracticeLanguageSwitcher,
): Boolean =
    hasReplyInvitation ||
        rejectedDraftEdit ||
        messageTooLong ||
        shouldShowSpeechPreparationHelp(
            context = context,
            target = target,
            showVoiceHelp = showVoiceHelp,
            speechState = speech.state,
            downloadsEnabled = downloadsEnabled,
        ) ||
        hasConversationVoiceUpgradeBanner(context, target, speech, downloadsEnabled) ||
        error != null ||
        chat.notice != null ||
        translation?.preparationFailed == true ||
        switcher.downloadingNames != null ||
        switcher.errorNotice != null ||
        chat.needsDeviceRecovery ||
        peer in chat.peersNeedingRecovery

@Composable
internal fun DirectConversationLifecycleEffects(
    chat: ChatSession,
    peer: UUID,
    lifecycle: LifecycleOwner,
    audio: ConversationAutoplay?,
    speech: SpeechPlayback,
    gestures: FullMessageGestures,
    translation: ConversationTranslation?,
    warmups: Map<String, String>,
    notificationEducation: ReplyNotificationEducation?,
    onForegroundChange: (Boolean) -> Unit,
    onVoiceHelpDismiss: () -> Unit,
) {
    DisposableEffect(audio, chat, peer) {
        val owner = WeakReference(chat)
        if (audio != null)
            chat.observeNewMessages(audio, peer) { id, _ ->
                audio.offerStored(id) { owner.get()?.messageOriginal(id) }
            }
        onDispose {
            if (audio != null) {
                chat.removeNewMessageObserver(audio)
                audio.close()
            }
        }
    }
    LaunchedEffect(speech) { speech.prepare(warmups) }
    LaunchedEffect(speech.state) { if (speech.state == SpeechState.READY) onVoiceHelpDismiss() }
    DisposableEffect(lifecycle, peer, speech, audio) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                onForegroundChange(false)
            }
            if (event == Lifecycle.Event.ON_STOP) {
                onForegroundChange(false)
                chat.flushCompose(peer)
                chat.composerActivity(peer, false)
                chat.visibleMessages(peer, emptyList(), emptyList())
                gestures.endTouchHold()
                audio?.background()
                speech.stop()
            }
            if (event == Lifecycle.Event.ON_RESUME) {
                onForegroundChange(true)
                translation?.refreshAvailability()
                speech.prepare(warmups)
            }
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose {
            lifecycle.lifecycle.removeObserver(observer)
            chat.composerActivity(peer, false)
            chat.visibleMessages(peer, emptyList(), emptyList())
        }
    }
    DisposableEffect(speech) { onDispose { speech.close() } }
    DisposableEffect(notificationEducation, peer) {
        onDispose { notificationEducation?.clearPresentation() }
    }
}

@Composable
internal fun DirectConversationVisibleMessagesEffect(
    chat: ChatSession,
    peer: UUID,
    list: LazyListState,
    messages: List<ChatItem>,
    messageTextInset: Int,
    foreground: Boolean,
    overlayOpen: Boolean,
    isMessageRequest: Boolean,
) {
    val latestMessages by rememberUpdatedState(messages)
    LaunchedEffect(chat, peer, foreground, overlayOpen, isMessageRequest) {
        try {
            snapshotFlow {
                val layout = list.layoutInfo
                if (!foreground || overlayOpen || isMessageRequest) emptyList<ChatItem>()
                else {
                    val visibleKeys =
                        layout.visibleItemsInfo
                            .filter { row ->
                                val overlap =
                                    minOf(row.offset + row.size, layout.viewportEndOffset) -
                                        maxOf(row.offset, layout.viewportStartOffset)
                                overlap >= minOf(row.size, messageTextInset * 2 + 24)
                            }
                            .map { it.key }
                            .toSet()
                    latestMessages.filter { it.id in visibleKeys && it.state != "imported" }
                }
            }
                .collect { visible ->
                    chat.visibleMessages(
                        peer,
                        visible.filter { !it.outgoing }.take(64).map { it.id },
                        visible
                            .filter {
                                it.outgoing && it.state in setOf("accepted", "delivered", "read")
                            }
                            .take(64)
                            .map { it.id },
                    )
                }
        } finally {
            chat.visibleMessages(peer, emptyList(), emptyList())
        }
    }
}

@Composable
internal fun DirectConversationOpenEffects(
    context: Context,
    chat: ChatSession,
    peer: UUID,
    source: String,
    target: String,
    translation: ConversationTranslation?,
    switcher: PracticeLanguageSwitcher,
    onRefresh: () -> Unit,
    onBlockBusyChange: (Boolean) -> Unit,
    onError: (String) -> Unit,
) {
    var autoRequestedModels by remember(source, target) { mutableStateOf(emptySet<String>()) }
    val missingInputs = translation?.missingInputLanguages.orEmpty()
    LaunchedEffect(missingInputs, translation?.preparationFailed, source, target) {
        val needed = buildSet {
            addAll(missingInputs)
            if (translation?.preparationFailed == true) {
                add(source)
                add(target)
            }
        }
        val fresh = needed - autoRequestedModels
        if (fresh.isNotEmpty()) {
            autoRequestedModels = autoRequestedModels + fresh
            switcher.requestModels(needed + setOf(source, target))
        }
    }
    LaunchedEffect(peer) {
        onRefresh()
        if (chat.contacts[peer]?.isGuest == true) {
            launch { suspendRunCatching { chat.refreshPeerProfile(peer) } }
        }
        onBlockBusyChange(true)
        try {
            // Silent on background block-status check; explicit user block/unblock reports errors.
            suspendRunCatching { chat.refreshBlock(peer) }
        } finally {
            onBlockBusyChange(false)
        }
        chat.synchronize()
    }
}

internal fun shouldMarkDirectConversationRead(
    followingLatest: Boolean,
    foreground: Boolean,
    uiActivelyVisible: Boolean,
): Boolean = followingLatest && foreground && uiActivelyVisible

internal data class DirectRefreshFlags(
    val loaded: Boolean,
    val followingLatest: Boolean,
    val foreground: Boolean,
    val isMessageRequest: Boolean,
    val blocked: Boolean,
)

@Composable
internal fun DirectConversationMarkReadEffect(
    context: Context,
    chat: ChatSession,
    peer: UUID,
    followingLatest: Boolean,
    foreground: Boolean,
    onClearNewBelow: () -> Unit,
) {
    LaunchedEffect(context, chat, peer, followingLatest, foreground, chat.revision) {
        if (followingLatest) onClearNewBelow()
        PushDelivery.activityVisibilityChanges.collect {
            if (
                shouldMarkDirectConversationRead(
                    followingLatest = followingLatest,
                    foreground = foreground,
                    uiActivelyVisible = PushDelivery.isUiActivelyVisible(context),
                )
            ) {
                chat.markReadAsync(peer)
            }
        }
    }
}

internal suspend fun refreshDirectConversationAsync(
    context: android.content.Context,
    chat: ChatSession,
    peer: UUID,
    qol: DirectConversationQolState,
    messages: List<ChatItem>,
    flags: DirectRefreshFlags,
    onMessages: (List<ChatItem>) -> Unit,
    onAddNewBelow: (Int) -> Unit,
    onInitialLoad: (draft: String, earlierAvailable: Boolean) -> Unit,
    onError: (String?) -> Unit,
) {
    try {
        val loadedData =
            withContext(chat.ioDispatcher) {
                val current = chat.messages(peer)
                val draft = if (!flags.loaded) chat.compose(peer) else null
                current to draft
            }
        val current = loadedData.first
        val ids = current.map { it.id }.toSet()
        if (flags.loaded && !flags.followingLatest) {
            onAddNewBelow(
                current.count { incoming ->
                    !incoming.outgoing && messages.none { it.id == incoming.id }
                }
            )
        }
        val merged =
            (current + messages.filter { it.id !in ids }).sortedWith(ChatItem.ascendingComparator)
        onMessages(merged)
        if (!flags.loaded) {
            onInitialLoad(loadedData.second.orEmpty(), current.size == 50)
            qol.captureUnreadIfNeeded(
                merged,
                chat.threads.firstOrNull { it.peer == peer }?.unread ?: 0,
                chat.profile?.id,
                flags.isMessageRequest,
                flags.blocked,
            )
        }
        if (
            shouldMarkDirectConversationRead(
                followingLatest = flags.followingLatest,
                foreground = flags.foreground,
                uiActivelyVisible = PushDelivery.isUiActivelyVisible(context),
            )
        ) {
            chat.markReadAsync(peer)
        }
        onError(null)
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (failure: Exception) {
        if (!isTransientSqliteBusy(failure)) {
            onError(context.getString(R.string.chat_saved_open_failed))
        }
    }
}

internal fun refreshDirectConversation(
    context: android.content.Context,
    chat: ChatSession,
    peer: UUID,
    qol: DirectConversationQolState,
    messages: List<ChatItem>,
    flags: DirectRefreshFlags,
    onMessages: (List<ChatItem>) -> Unit,
    onAddNewBelow: (Int) -> Unit,
    onInitialLoad: (draft: String, earlierAvailable: Boolean) -> Unit,
    onError: (String?) -> Unit,
) {
    try {
        val current = chat.messages(peer)
        val ids = current.map { it.id }.toSet()
        if (flags.loaded && !flags.followingLatest) {
            onAddNewBelow(
                current.count { incoming ->
                    !incoming.outgoing && messages.none { it.id == incoming.id }
                }
            )
        }
        val merged =
            (current + messages.filter { it.id !in ids }).sortedWith(ChatItem.ascendingComparator)
        onMessages(merged)
        if (!flags.loaded) {
            onInitialLoad(chat.compose(peer), current.size == 50)
            qol.captureUnreadIfNeeded(
                merged,
                chat.threads.firstOrNull { it.peer == peer }?.unread ?: 0,
                chat.profile?.id,
                flags.isMessageRequest,
                flags.blocked,
            )
        }
        if (
            shouldMarkDirectConversationRead(
                followingLatest = flags.followingLatest,
                foreground = flags.foreground,
                uiActivelyVisible = PushDelivery.isUiActivelyVisible(context),
            )
        ) {
            chat.markRead(peer)
        }
        onError(null)
    } catch (failure: Exception) {
        if (!isTransientSqliteBusy(failure)) {
            onError(context.getString(R.string.chat_saved_open_failed))
        }
    }
}
